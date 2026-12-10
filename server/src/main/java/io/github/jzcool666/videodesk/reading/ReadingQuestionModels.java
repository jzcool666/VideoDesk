// 把用户提交的选区、后台使用的来源快照和回答分开建模。沿 Snapshot 读可以看清模型当时获得的材料。
package io.github.jzcool666.videodesk.reading;

import jakarta.validation.constraints.*;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonInclude;

public final class ReadingQuestionModels {
    private ReadingQuestionModels() {}
    public record Submit(
            @NotBlank @Pattern(regexp="[a-f0-9]{64}") String sourceVersion,
            @NotBlank @Pattern(regexp="(?:(?:segment|subtitle)-[0-9]{1,6}|utterance-[0-9]{1,6}-[0-9]{1,6})") String chapterId,
            @NotBlank @Pattern(regexp="ASR|OCR|FRAME|SUBTITLE") String source,
            @NotNull @Size(max=12000) String quote,
            @NotBlank @Size(max=500) String question,
            @NotBlank @Pattern(regexp="[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}") String requestId,
            boolean retry, @Min(0) @Max(3) int attempt,
            @Min(0) @Max(100000) Integer frameIndex) {
        public Submit(String version,String chapter,String source,String quote,String question,String requestId,boolean retry,int attempt) {
            this(version,chapter,source,quote,question,requestId,retry,attempt,null);
        }
    }
    /** Only this server-verified selection is sent to the model; no whole-video history. */
    public record Snapshot(String sourceVersion, String chapterId, long startMs, long endMs,
            String source, String quote, String question,
            @JsonInclude(JsonInclude.Include.NON_NULL) FrameIdentity frame) {
        public Snapshot(String version,String chapter,long start,long end,String source,String quote,String question) {
            this(version,chapter,start,end,source,quote,question,null);
        }
    }
    public record FrameIdentity(int index,String objectRef,Long timestampMs,String sha256) {}
    public record Citation(String quote) {}
    public record Answer(String answer, boolean insufficient, List<Citation> citations) {}
    public record Generated(Answer answer, String model, Integer inputTokens, Integer outputTokens) {}
    public record Row(long id, long mediaId, String requestId, String sourceVersion, String status,
            int attempt, String snapshot, String result, String error, String leaseToken) {}
    public record View(long id, String requestId, String sourceVersion, String status, int attempt,
            Snapshot selection, Answer answer, String error) {}
}
