package io.github.jzcool666.videodesk.parsing;

import io.github.jzcool666.videodesk.dto.VideoContext;
import java.util.List;

/**
 * Canonical, versioned view of one parsed media record.
 *
 * <p>Reading, research and the Agent all consume this boundary instead of understanding the
 * checkpoint table shape. {@link #sourceVersion()} is the same digest the reading page already
 * exposes for legacy rows.
 */
public record ParsedMedia(
    String source, List<VideoContext.VideoSegment> segments, String sourceVersion, Boolean visualsParsed) {
  public ParsedMedia(String source, List<VideoContext.VideoSegment> segments, String sourceVersion) {
    this(source, segments, sourceVersion, null);
  }
  public ParsedMedia {
    if (source == null || source.isBlank())
      throw new IllegalArgumentException("video source is required");
    segments = segments == null ? List.of() : List.copyOf(segments);
    sourceVersion = sourceVersion == null ? SourceVersions.of(source, segments) : sourceVersion;
  }

  public static ParsedMedia of(VideoContext context) {
    if (context == null) return null;
    return new ParsedMedia(
        context.source(),
        context.segments(),
        SourceVersions.of(context.source(), context.segments()), context.visualsParsed());
  }

  public VideoContext context(String userGoal) {
    return new VideoContext(source, userGoal, segments, visualsParsed);
  }

  public boolean needsVisuals() { return Boolean.FALSE.equals(visualsParsed); }

  public String transcriptText() {
    return context("").transcriptText();
  }

  public boolean hasSearchableText() {
    return segments.stream()
        .anyMatch(
            segment ->
                !segment.transcript().isBlank()
                    || segment.ocrTexts().stream().anyMatch(text -> !text.isBlank()));
  }
}
