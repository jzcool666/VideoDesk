// 长视频材料过多时，先选与用户目标有关的分块。评审要求补充证据时再据评语检索，把合适的原始片段交给下一轮。
package io.github.jzcool666.videodesk.retrieval;

import io.github.jzcool666.videodesk.analysis.AgentCheckpointService;
import io.github.jzcool666.videodesk.analysis.AgentTelemetry;
import io.github.jzcool666.videodesk.dto.AgentState;
import io.github.jzcool666.videodesk.dto.VideoChunk;
import io.github.jzcool666.videodesk.dto.VideoContext;
import io.github.jzcool666.videodesk.dto.VideoEvidenceHit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class LongVideoContextService {

    private static final long CHUNK_MS = 5 * 60 * 1000L;
    private static final int MAX_CONTEXT_CHARS = 24_000;

    private final AgentTelemetry telemetry;
    private final VideoEvidenceRetrievalService retrievalService;
    private final io.github.jzcool666.videodesk.retrieval.MediaIndexService indexes;

    public LongVideoContextService(AgentTelemetry telemetry,
                                   AgentCheckpointService checkpointService,
                                   VideoChunkingService chunkingService,
                                   VideoEvidenceRetrievalService retrievalService, io.github.jzcool666.videodesk.retrieval.MediaIndexService indexes) {
        this.telemetry = telemetry;
        this.retrievalService = retrievalService;this.indexes=indexes;
    }

    public VideoContext selectRelevant(VideoContext context) {
        return selectRelevant(null, context);
    }

    public VideoContext selectRelevant(Long mediaId, VideoContext context) {
        if (context.segments().isEmpty()
                || context.segments().get(context.segments().size() - 1).endMs() <= CHUNK_MS) {
            return withinBudget(context, context.segments());
        }

        List<VideoChunk> chunks = resolveChunks(mediaId, context.segments());
        List<VideoContext.VideoSegment> selectedSegments =
                retrievalService.retrieve(mediaId, context.userGoal(), chunks);
        return withinBudget(context, selectedSegments);
    }

    public List<VideoEvidenceHit> searchEvidence(Long mediaId, VideoContext context) {
        if (context.segments().isEmpty()) return List.of();
        List<VideoChunk> chunks = resolveChunks(mediaId, context.segments());
        return retrievalService.search(mediaId, context.userGoal(), chunks);
    }

    public VideoContext refineForCritique(Long mediaId,
                                          VideoContext fullContext,
                                          VideoContext selectedContext,
                                          AgentState.CriticResult critique) {
        Map<String, VideoContext.VideoSegment> segments = new LinkedHashMap<>();
        List<Long> requiredTimestamps = critique == null ? List.of() : critique.requiredTimestamps();
        fullContext.segments().stream()
                .filter(segment -> requiredTimestamps.stream().anyMatch(timestamp ->
                        nearSegment(timestamp, segment)))
                .forEach(segment -> segments.put(segmentKey(segment), segment));

        String critiqueQuery = critiqueQuery(fullContext.userGoal(), critique);
        VideoContext retryContext = selectRelevant(mediaId,
                new VideoContext(fullContext.source(), critiqueQuery, fullContext.segments()));
        retryContext.segments().forEach(segment -> segments.putIfAbsent(segmentKey(segment), segment));
        selectedContext.segments().forEach(segment -> segments.putIfAbsent(segmentKey(segment), segment));
        return withinBudget(fullContext, new ArrayList<>(segments.values()));
    }

    private String critiqueQuery(String goal, AgentState.CriticResult critique) {
        if (critique == null) return goal;
        return String.join("\n",
                goal,
                String.join(" ", critique.feedback() == null ? List.of() : critique.feedback()),
                String.join(" ", critique.missingRequirements() == null ? List.of() : critique.missingRequirements()),
                String.join(" ", critique.unsupportedClaims() == null ? List.of() : critique.unsupportedClaims()));
    }

    private String segmentKey(VideoContext.VideoSegment segment) {
        return segment.startMs() + ":" + segment.endMs();
    }

    // 选中的片段仍可能很多，这里把交给模型的上下文限制在预算内，保留原片段的时间坐标以供引用。
    private VideoContext withinBudget(VideoContext context,
                                      List<VideoContext.VideoSegment> candidates) {
        List<VideoContext.VideoSegment> selected = new ArrayList<>();
        int usedChars = 0;
        for (VideoContext.VideoSegment segment : candidates) {
            int segmentChars = segment.transcript().length()
                    + segment.ocrTexts().stream().mapToInt(String::length).sum();
            if (!selected.isEmpty() && usedChars + segmentChars > MAX_CONTEXT_CHARS) continue;
            selected.add(segment);
            usedChars += segmentChars;
        }
        telemetry.incrementCurrent("contextSegmentsDropped", candidates.size() - selected.size());
        telemetry.valueCurrent("contextChars", usedChars);
        selected.sort(Comparator.comparingLong(VideoContext.VideoSegment::startMs));
        return new VideoContext(context.source(), context.userGoal(), selected);
    }

    private boolean nearSegment(long timestamp, VideoContext.VideoSegment segment) {
        long margin = Math.max(60_000L, segment.endMs() - segment.startMs());
        return timestamp >= Math.max(0, segment.startMs() - margin)
                && timestamp < segment.endMs() + margin;
    }

    private List<VideoChunk> resolveChunks(Long mediaId,
                                           List<VideoContext.VideoSegment> segments) {
        if(mediaId!=null)return indexes.chunks(mediaId,segments);
        return segments.stream().map(segment->new VideoChunk(segment.startMs(),segment.endMs(),segment.transcript(),List.of(),List.of(segment),List.of())).toList();
    }

}
