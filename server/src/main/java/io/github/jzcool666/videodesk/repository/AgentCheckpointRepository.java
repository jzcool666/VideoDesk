// MySQL 保存可恢复的检查点，Redis 缩短读取时间。
// 沿 read 看缓存未命中怎样回源，沿 write 看事务提交后何时更新缓存。
package io.github.jzcool666.videodesk.repository;

import io.github.jzcool666.videodesk.dto.TaskStage;
import io.github.jzcool666.videodesk.mapper.AgentCheckpointMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;

/** MySQL 保存恢复真源，Redis 只承担热数据读取。 */
@Repository
public class AgentCheckpointRepository {

    private static final Logger log = LoggerFactory.getLogger(AgentCheckpointRepository.class);
    private static final Duration CACHE_TTL = Duration.ofDays(7);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final AgentCheckpointMapper checkpointMapper;

    public AgentCheckpointRepository(StringRedisTemplate redisTemplate,
                                     ObjectMapper objectMapper,
                                     AgentCheckpointMapper checkpointMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.checkpointMapper = checkpointMapper;
    }

    public <T> T read(Long mediaId,
                      String checkpointName,
                      String redisKey,
                      String field,
                      Class<T> type) {
        return read(mediaId, checkpointName, redisKey, field,
                value -> objectMapper.readValue(value, type));
    }

    public <T> T read(Long mediaId,
                      String checkpointName,
                      String redisKey,
                      String field,
                      TypeReference<T> type) {
        return read(mediaId, checkpointName, redisKey, field,
                value -> objectMapper.readValue(value, type));
    }

    public String currentSourceVersion(Long mediaId) {
        String payload = checkpointMapper.findPayload(mediaId, "media:context");
        if (payload == null) return null;
        try {
            var context = objectMapper.readValue(payload, io.github.jzcool666.videodesk.dto.VideoContext.class);
            return io.github.jzcool666.videodesk.parsing.SourceVersions.of(context);
        } catch (java.io.IOException error) {
            throw new IllegalStateException("读取当前解析版本失败", error);
        }
    }

    public TaskStage readStage(Long mediaId, String checkpointName, String redisKey) {
        try {
            Object cached = redisTemplate.opsForHash().get(redisKey, "stage");
            if (cached != null) {
                TaskStage stage = TaskStage.from(cached.toString());
                if (stage != null) return stage;
                redisTemplate.opsForHash().delete(redisKey, "stage");
            }
        } catch (RuntimeException e) {
            log.warn("agent_checkpoint_stage_cache_read_failed mediaId={}", mediaId, e);
        }
        String persisted = checkpointMapper.findStage(mediaId, checkpointName);
        if (persisted != null) cacheStage(redisKey, persisted);
        return TaskStage.from(persisted);
    }

    @Transactional
    public void write(Long mediaId,
                      String checkpointName,
                      String stageCheckpointName,
                      String redisKey,
                      String field,
                      TaskStage stage,
                      Object value) {
        try {
            String payload = objectMapper.writeValueAsString(value);
            // 数据库是恢复真源，缓存失效只影响速度，不影响用户继续任务。
            if ("result".equals(field)) checkpointMapper.archiveResult(mediaId, checkpointName, payload);
            checkpointMapper.upsert(mediaId, checkpointName, stage.name(), payload);
            checkpointMapper.upsert(mediaId, stageCheckpointName, stage.name(), null);
            afterCommit(() -> cacheField(redisKey, field, payload, stage.name()));
        } catch (Exception e) {
            throw new IllegalStateException("保存 Agent Checkpoint 失败", e);
        }
    }

    @Transactional
    public void writeStandalone(Long mediaId,
                                String checkpointName,
                                String redisKey,
                                String field,
                                TaskStage stage,
                                Object value) {
        try {
            String payload = objectMapper.writeValueAsString(value);
            checkpointMapper.upsert(mediaId, checkpointName, stage.name(), payload);
            afterCommit(() -> cacheField(redisKey, field, payload, stage.name()));
        } catch (Exception e) {
            throw new IllegalStateException("保存 Agent Checkpoint 失败", e);
        }
    }

    public void writeStage(Long mediaId,
                           String checkpointName,
                           String redisKey,
                           TaskStage stage) {
        checkpointMapper.upsert(mediaId, checkpointName, stage.name(), null);
        cacheStage(redisKey, stage.name());
    }

    @Transactional
    public void deleteByPrefix(Long mediaId, String checkpointPrefix) {
        checkpointMapper.archiveResult(mediaId, checkpointPrefix + "result", null);
        checkpointMapper.deleteByPrefix(mediaId, checkpointPrefix);
    }

    @Transactional
    public void delete(Long mediaId, String checkpointName, String redisKey) {
        checkpointMapper.delete(mediaId, checkpointName);
        afterCommit(() -> {
            try {
                redisTemplate.delete(redisKey);
            } catch (RuntimeException e) {
                log.warn("agent_checkpoint_cache_delete_failed key={}", redisKey, e);
            }
        });
    }

    public void deleteByMediaId(Long mediaId) {
        checkpointMapper.deleteByMediaId(mediaId);
    }

    private <T> T read(Long mediaId,
                       String checkpointName,
                       String redisKey,
                       String field,
                       JsonReader<T> reader) {
        try {
            Object cached = redisTemplate.opsForHash().get(redisKey, field);
            if (cached != null) return reader.read(cached.toString());
        } catch (Exception e) {
            log.warn("agent_checkpoint_cache_read_failed key={} field={}", redisKey, field, e);
            evictField(redisKey, field, e);
        }
        try {
            String payload = checkpointMapper.findPayload(mediaId, checkpointName);
            if (payload == null) return null;
            T value = reader.read(payload);
            // A plan/result row records when that particular value was written, not the
            // current workflow stage. Rehydrating an older field must not rewind progress.
            cacheField(redisKey, field, payload, null);
            return value;
        } catch (Exception e) {
            throw new IllegalStateException("读取 Agent Checkpoint 失败: " + checkpointName, e);
        }
    }

    private void cacheField(String key, String field, String payload, String stage) {
        try {
            redisTemplate.opsForHash().put(key, field, payload);
            if (stage != null) redisTemplate.opsForHash().put(key, "stage", stage);
            redisTemplate.expire(key, CACHE_TTL);
        } catch (RuntimeException e) {
            log.warn("agent_checkpoint_cache_write_failed key={} field={}", key, field, e);
            evictFields(key, e, field, "stage");
        }
    }

    private void cacheStage(String key, String stage) {
        try {
            redisTemplate.opsForHash().put(key, "stage", stage);
            redisTemplate.expire(key, CACHE_TTL);
        } catch (RuntimeException e) {
            log.warn("agent_checkpoint_stage_cache_write_failed key={}", key, e);
            evictFields(key, e, "stage");
        }
    }

    private void evictField(String key, String field, Exception originalError) {
        evictFields(key, originalError, field);
    }

    private void evictFields(String key, Exception originalError, String... fields) {
        try {
            redisTemplate.opsForHash().delete(key, (Object[]) fields);
        } catch (RuntimeException cleanupError) {
            originalError.addSuppressed(cleanupError);
        }
    }

    // 事务回滚后数据库不会出现这次写入，所以缓存更新也应等提交成功再执行，避免页面读到未保存的值。
    private void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }

    @FunctionalInterface
    private interface JsonReader<T> {
        T read(String value) throws Exception;
    }
}
