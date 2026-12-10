// 把检查点字段和分析历史映射到 SQL。
// 需要原子比对来源版本时，findPayloadForUpdate 会锁定目标行。
package io.github.jzcool666.videodesk.mapper;

import io.github.jzcool666.videodesk.parsing.AnalysisResultReader.HistoryEntry;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface AgentCheckpointMapper {

    @Select("""
            SELECT payload FROM agent_checkpoints
            WHERE media_id = #{mediaId} AND checkpoint_key LIKE 'goal:%:result'
              AND stage IN ('ANALYSIS_COMPLETED', 'ANALYSIS_COMPLETED_WITH_WARNINGS')
            ORDER BY updated_at DESC, checkpoint_key DESC LIMIT 1
            """)
    String latestCompletedResult(@Param("mediaId") Long mediaId);

    @Select("SELECT payload FROM agent_checkpoints WHERE media_id = #{mediaId} AND checkpoint_key = #{checkpointKey}")
    String findPayload(@Param("mediaId") Long mediaId,
                       @Param("checkpointKey") String checkpointKey);

    @Select("""
            SELECT SUBSTRING(checkpoint_key,9) AS id, JSON_UNQUOTE(JSON_EXTRACT(payload,'$.goal')) AS goal,
                   updated_at AS savedAt
            FROM agent_checkpoints WHERE media_id=#{mediaId} AND checkpoint_key LIKE 'history:%' AND JSON_VALID(payload)
            ORDER BY updated_at DESC, checkpoint_key
            """)
    List<HistoryEntry> history(@Param("mediaId") long mediaId);

    /** Locks the checkpoint row so a captured source version can be checked and written atomically. */
    @Select("SELECT payload FROM agent_checkpoints WHERE media_id = #{mediaId} AND checkpoint_key = #{checkpointKey} FOR UPDATE")
    String findPayloadForUpdate(@Param("mediaId") Long mediaId,
                                @Param("checkpointKey") String checkpointKey);

    @Select("SELECT stage FROM agent_checkpoints WHERE media_id = #{mediaId} AND checkpoint_key = #{checkpointKey}")
    String findStage(@Param("mediaId") Long mediaId,
                     @Param("checkpointKey") String checkpointKey);

    @Insert("""
            INSERT INTO agent_checkpoints(media_id, checkpoint_key, stage, payload)
            VALUES(#{mediaId}, #{checkpointKey}, #{stage}, #{payload})
            ON DUPLICATE KEY UPDATE stage = VALUES(stage), payload = VALUES(payload), updated_at = CURRENT_TIMESTAMP(3)
            """)
    void upsert(@Param("mediaId") Long mediaId,
                @Param("checkpointKey") String checkpointKey,
                @Param("stage") String stage,
                @Param("payload") String payload);

    @Insert("""
            INSERT IGNORE INTO agent_checkpoints(media_id, checkpoint_key, stage, payload, updated_at)
            SELECT media_id, CONCAT('history:', SHA2(CONCAT(checkpoint_key,payload),256)), stage, payload, updated_at
            FROM agent_checkpoints WHERE media_id=#{mediaId} AND checkpoint_key=#{checkpointKey}
              AND payload IS NOT NULL AND (#{replacement} IS NULL OR BINARY payload != BINARY #{replacement})
            """)
    void archiveResult(@Param("mediaId") Long mediaId, @Param("checkpointKey") String checkpointKey,
                       @Param("replacement") String replacement);

    @Delete("DELETE FROM agent_checkpoints WHERE media_id = #{mediaId} AND checkpoint_key LIKE CONCAT(#{prefix}, '%')")
    void deleteByPrefix(@Param("mediaId") Long mediaId, @Param("prefix") String prefix);

    @Delete("DELETE FROM agent_checkpoints WHERE media_id = #{mediaId} AND checkpoint_key = #{checkpointKey}")
    void delete(@Param("mediaId") Long mediaId, @Param("checkpointKey") String checkpointKey);

    @Delete("DELETE FROM agent_checkpoints WHERE media_id = #{mediaId}")
    void deleteByMediaId(@Param("mediaId") Long mediaId);
}
