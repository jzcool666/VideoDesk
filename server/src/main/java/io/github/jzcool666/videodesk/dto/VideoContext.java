// 一次解析得到的时间轴。每段可同时含转写、画面文字和帧引用；阅读、检索和模型分析都以这些材料为来源。
package io.github.jzcool666.videodesk.dto;

import java.util.List;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 将视频中的语音和画面信息按时间轴整理成 Agent 可消费的统一上下文。
 */
public record VideoContext(
        String source,
        String userGoal,
        List<VideoSegment> segments,
        @JsonInclude(JsonInclude.Include.NON_NULL) Boolean visualsParsed
) {
    /** Missing coverage metadata means a legacy context; retain its existing reuse behavior. */
    public VideoContext(String source, String userGoal, List<VideoSegment> segments) {
        this(source, userGoal, segments, null);
    }
    public VideoContext {
        if (source == null || source.isBlank()) throw new IllegalArgumentException("video source is required");
        userGoal = userGoal == null ? "" : userGoal.trim();
        segments = segments == null ? List.of() : List.copyOf(segments);
    }

    public record VideoSegment(
            long startMs,
            long endMs,
            String transcript,
            List<String> ocrTexts,
            List<String> evidenceFrames,
            @JsonInclude(JsonInclude.Include.NON_EMPTY) List<FrameRef> frameRefs,
            @JsonInclude(JsonInclude.Include.NON_EMPTY) List<TranscriptSegment> transcriptCues
    ) {
        public VideoSegment(long startMs,long endMs,String transcript,List<String> ocrTexts,List<String> evidenceFrames) {
            this(startMs,endMs,transcript,ocrTexts,evidenceFrames,List.of(),List.of());
        }
        public VideoSegment(long startMs,long endMs,String transcript,List<String> ocrTexts,List<String> evidenceFrames,List<FrameRef> frameRefs){this(startMs,endMs,transcript,ocrTexts,evidenceFrames,frameRefs,List.of());}
        public VideoSegment {
            if (startMs < 0 || endMs <= startMs) throw new IllegalArgumentException("invalid segment range");
            transcript = transcript == null ? "" : transcript.trim();
            ocrTexts = ocrTexts == null ? List.of() : List.copyOf(ocrTexts);
            evidenceFrames = evidenceFrames == null ? List.of() : List.copyOf(evidenceFrames);
            frameRefs = frameRefs == null ? List.of() : List.copyOf(frameRefs);
            transcriptCues = transcriptCues == null ? List.of() : List.copyOf(transcriptCues);
        }
    }

    /** Timestamp comes from decoded frame PTS, never from the containing minute window. */
    public record FrameRef(String source, Long timestampMs) {
        public FrameRef {if(source==null || source.isBlank() || (timestampMs!=null && timestampMs<0))throw new IllegalArgumentException("invalid frame reference");}
    }

    public String transcriptText() {
        return segments.stream()
                .map(VideoSegment::transcript)
                .filter(text -> !text.isBlank())
                .collect(java.util.stream.Collectors.joining("\n"));
    }
}
