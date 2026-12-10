// 对照改名和删除时的数据库、存储与缓存调用。有一个重要场景是旧列表查询在删除之后才返回。
package io.github.jzcool666.videodesk.media;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import io.github.jzcool666.videodesk.analysis.AgentCheckpointService;
import io.github.jzcool666.videodesk.analysis.AgentTelemetry;
import io.github.jzcool666.videodesk.entity.MediaFile;
import io.github.jzcool666.videodesk.infrastructure.retrieval.QdrantVectorStore;
import io.github.jzcool666.videodesk.infrastructure.storage.MinioUtils;
import io.github.jzcool666.videodesk.mapper.MediaFileMapper;
import io.github.jzcool666.videodesk.parsing.VideoContextService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class MediaServiceTest {
    @Test
    void displayNamePersistsWithoutTouchingSourceIdentityAndInvalidatesList() {
        MediaFileMapper mapper = mock(MediaFileMapper.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("videodesk:media:list:v4:user:7:generation")).thenReturn("before");
        MediaFile media = source();
        when(mapper.selectById(42L)).thenReturn(media);
        when(mapper.update(isNull(), any())).thenReturn(1);
        MediaService service = mediaService(mapper, redis);

        MediaFile updated = service.updateDisplayName(42L, 7L, "  项目说明视频  ");
        assertEquals("项目说明视频", updated.getDisplayName());
        assertEquals("source.mp4", updated.getFilename());
        assertEquals("stored-object", updated.getFilePath());
        assertEquals("source-hash", updated.getContentHash());
        verify(mapper).update(isNull(), argThat(w -> w.getSqlSet().startsWith("display_name=")));
        verify(redis).delete("videodesk:media:list:v4:user:7:before");
    }

    @Test
    void blankDisplayNameClearsAliasAndUsesOriginalFilename() {
        MediaFileMapper mapper = mock(MediaFileMapper.class);
        MediaFile media = source(); media.setDisplayName("旧备注");
        when(mapper.selectById(42L)).thenReturn(media);
        when(mapper.update(isNull(), any())).thenReturn(1);
        var updated = mediaService(mapper, mock(StringRedisTemplate.class)).updateDisplayName(42L, 7L, "  ");
        assertNull(updated.getDisplayName());
        assertEquals("source.mp4", io.github.jzcool666.videodesk.dto.MediaSummary.from(updated).displayTitle());
    }

    @Test
    void otherAccountsCannotRenameMedia() {
        MediaFileMapper mapper = mock(MediaFileMapper.class);
        when(mapper.selectById(42L)).thenReturn(source());
        assertThrows(SecurityException.class, () -> mediaService(mapper, mock(StringRedisTemplate.class))
                .updateDisplayName(42L, 8L, "禁止"));
        verify(mapper, never()).update(any(), any());
    }

    @Test
    void invalidNamesNeverReachUpdate() {
        MediaFileMapper mapper = mock(MediaFileMapper.class);
        when(mapper.selectById(42L)).thenReturn(source());
        var service = mediaService(mapper, mock(StringRedisTemplate.class));
        for (String name : new String[]{null, "a".repeat(121), "two\nlines", "hidden\u0000name"})
            assertThrows(IllegalArgumentException.class, () -> service.updateDisplayName(42L, 7L, name));
        verify(mapper, never()).update(any(), any());
    }

    @Test
    void deletionBetweenOwnershipCheckAndRenameDoesNotReportSuccess() {
        MediaFileMapper mapper = mock(MediaFileMapper.class);
        when(mapper.selectById(42L)).thenReturn(source());
        assertThrows(java.util.NoSuchElementException.class, () -> mediaService(mapper, mock(StringRedisTemplate.class))
                .updateDisplayName(42L, 7L, "已删除"));
    }

    private MediaFile source() {
        MediaFile media = new MediaFile(); media.setId(42L); media.setUserId(7L);
        media.setFilename("source.mp4"); media.setFilePath("stored-object"); media.setContentHash("source-hash");
        return media;
    }

    private MediaService mediaService(MediaFileMapper mapper, StringRedisTemplate redis) {
        return new MediaService(mapper, redis, mock(MinioUtils.class), new ObjectMapper(),
                mock(AgentCheckpointService.class), mock(AgentTelemetry.class),
                mock(QdrantVectorStore.class), mock(VideoContextService.class));
    }

    @Test
    void deletionAttemptsIndependentCleanupAndInvalidatesListAfterFailures() {
        MediaFileMapper mapper = mock(MediaFileMapper.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("videodesk:media:list:v4:user:7:generation")).thenReturn("before");
        AgentCheckpointService checkpoints = mock(AgentCheckpointService.class);
        AgentTelemetry telemetry = mock(AgentTelemetry.class);
        QdrantVectorStore vectors = mock(QdrantVectorStore.class);
        VideoContextService contexts = mock(VideoContextService.class);
        MediaService service = new MediaService(mapper, redis, mock(MinioUtils.class),
                new ObjectMapper(), checkpoints, telemetry, vectors, contexts);
        MediaFile media = new MediaFile();
        media.setId(42L);
        media.setUserId(7L);
        when(mapper.selectById(42L)).thenReturn(media);
        when(redis.delete(anyCollection())).thenThrow(new IllegalStateException("Redis unavailable"));
        doThrow(new IllegalStateException("frame cleanup failed")).when(contexts).deleteEvidenceFrames(null);
        doThrow(new IllegalStateException("telemetry unavailable")).when(telemetry).deleteTask(42L);

        assertDoesNotThrow(() -> service.deleteOwnedMedia(42L, 7L));

        verify(mapper).deleteById(42L);
        verify(checkpoints).deleteMedia(42L);
        verify(vectors).deleteMedia(42L);
        verify(redis).delete("videodesk:media:list:v4:user:7:before");
    }

    @Test
    void aListQueryFinishingAfterDeletionCannotRestoreTheOldCacheForFutureReaders() {
        MediaFileMapper mapper = mock(MediaFileMapper.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        Map<String, String> cache = new HashMap<>();
        when(values.get(anyString())).thenAnswer(call -> cache.get(call.getArgument(0)));
        when(values.setIfAbsent(anyString(), anyString()))
                .thenAnswer(call -> cache.putIfAbsent(call.getArgument(0), call.getArgument(1)) == null);
        doAnswer(call -> { cache.put(call.getArgument(0), call.getArgument(1)); return null; })
                .when(values).set(anyString(), anyString());
        doAnswer(call -> { cache.put(call.getArgument(0), call.getArgument(1)); return null; })
                .when(values).set(anyString(), anyString(), anyLong(), any(TimeUnit.class));
        when(redis.delete(anyString())).thenAnswer(call -> cache.remove(call.getArgument(0)) != null);
        MediaService service = new MediaService(mapper, redis, mock(MinioUtils.class), new ObjectMapper(),
                mock(AgentCheckpointService.class), mock(AgentTelemetry.class),
                mock(QdrantVectorStore.class), mock(VideoContextService.class));
        MediaFile deleted = new MediaFile(); deleted.setId(42L);
        when(mapper.selectList(any())).thenAnswer(call -> {
            service.invalidateUserList(7L);
            return List.of(deleted); // Snapshot was read just before the delete committed.
        }).thenReturn(List.of());

        assertEquals(1, service.listByUser(7L).size());
        assertTrue(service.listByUser(7L).isEmpty());
        assertTrue(service.listByUser(7L).isEmpty());
        verify(mapper, times(2)).selectList(any());
    }
}
