package io.github.jzcool666.videodesk.parsing;

import io.github.jzcool666.videodesk.dto.TranscriptSegment;
import io.github.jzcool666.videodesk.dto.VideoContext;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns real sentence-level ASR cues into the same sixty-second segment shape the Agent and
 * reading pages already consume. Cue timestamps are preserved verbatim in {@code transcriptCues};
 * the containing window is only a grouping range and is never presented as a precise capture time.
 */
public final class ParsedMediaAssembler {

    public static final long SEGMENT_MS = 60_000L;

    private ParsedMediaAssembler() {
    }

    public static List<VideoContext.VideoSegment> fromTimedCues(List<TranscriptSegment> cues) {
        return withTranscript(List.of(), cues);
    }

    /**
     * Replaces the transcript of the parsed context with a fresh timed ASR result while keeping
     * every existing OCR text, evidence frame and frame reference (and its exact timestamp).
     */
    public static List<VideoContext.VideoSegment> withTranscript(
            List<VideoContext.VideoSegment> existing, List<TranscriptSegment> cues) {
        Map<Long, ParsedMediaAssembler.Window> windows = new LinkedHashMap<>();
        if (existing != null) {
            for (VideoContext.VideoSegment segment : existing) {
                windows.put(windowStart(segment.startMs()), Window.from(segment));
            }
        }
        if (cues != null) {
            for (TranscriptSegment cue : cues) {
                if (cue == null) continue;
                windows.computeIfAbsent(windowStart(cue.startMs()), Window::new).cues.add(cue);
            }
        }
        return windows.values().stream()
                .sorted(Comparator.comparingLong(window -> window.startMs))
                .map(Window::build)
                .toList();
    }

    private static long windowStart(long timestampMs) {
        return Math.max(0, timestampMs) / SEGMENT_MS * SEGMENT_MS;
    }

    private static final class Window {
        private final long startMs;
        private final List<String> ocrTexts = new ArrayList<>();
        private final List<String> evidenceFrames = new ArrayList<>();
        private final List<VideoContext.FrameRef> frameRefs = new ArrayList<>();
        private final List<TranscriptSegment> cues = new ArrayList<>();
        private String originalTranscript = "";

        private Window(long startMs) {
            this.startMs = startMs;
        }

        private static Window from(VideoContext.VideoSegment segment) {
            Window window = new Window(windowStart(segment.startMs()));
            window.originalTranscript = segment.transcript();
            window.ocrTexts.addAll(segment.ocrTexts());
            window.evidenceFrames.addAll(segment.evidenceFrames());
            window.frameRefs.addAll(segment.frameRefs());
            window.cues.addAll(segment.transcriptCues());
            return window;
        }

        private VideoContext.VideoSegment build() {
            String transcript = cues.isEmpty()
                    ? originalTranscript
                    : cues.stream().map(TranscriptSegment::text)
                            .filter(text -> !text.isBlank())
                            .collect(java.util.stream.Collectors.joining("\n"));
            return new VideoContext.VideoSegment(
                    startMs,
                    startMs + SEGMENT_MS,
                    transcript,
                    ocrTexts,
                    evidenceFrames,
                    frameRefs,
                    cues);
        }
    }
}
