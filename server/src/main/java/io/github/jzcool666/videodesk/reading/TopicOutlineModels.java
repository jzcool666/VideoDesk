// 一个目录从片段来源快照生成，结果组织为主题节点。阅读节点字段，再看前端如何借片段引用定位视频。
package io.github.jzcool666.videodesk.reading;

import jakarta.validation.constraints.*;
import java.util.List;

public final class TopicOutlineModels {
    private TopicOutlineModels() {}
    public record Submit(@NotBlank @Pattern(regexp="[a-f0-9]{64}") String sourceVersion,
            boolean retry, @PositiveOrZero int attempt) {}
    public record Source(String id, long startMs, long endMs, String transcript, List<String> ocrTexts) {}
    public record Snapshot(List<Source> sources) {}
    public record Topic(String title, List<String> segmentIds, List<Topic> children) {}
    public record Draft(List<Topic> topics) {}
    public record Node(String id, String title, long startMs, long endMs, List<String> segmentIds,
            List<Node> children) {}
    public record View(Long id, String sourceVersion, String status, int attempt,
            String error, List<Node> topics) {
        public static View empty(String version) {return new View(null,version,"NOT_STARTED",0,null,List.of());}
    }
    public record Row(long id, long mediaId, String sourceVersion, String status, int attempt,
            String snapshot, String result, String error, String leaseToken) {}
    public record Generated(Draft draft, String model, Integer inputTokens, Integer outputTokens) {}
}
