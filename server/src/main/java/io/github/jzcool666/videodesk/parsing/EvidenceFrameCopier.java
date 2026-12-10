// 复用其他媒体的解析内容时，为目标媒体复制证据帧并重写引用。复制中途失败时只清理本次新建的对象。
package io.github.jzcool666.videodesk.parsing;

import io.github.jzcool666.videodesk.dto.VideoContext;
import io.github.jzcool666.videodesk.infrastructure.storage.MinioUtils;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Copies managed evidence frames when a parsed context is reused for another media record.
 *
 * <p>Only files under the managed {@code evidence-frames/} prefix are real pictures. Legacy {@code
 * source#timestampMs=...} placeholders are left untouched and are never counted as images. A
 * partial copy is rolled back, so a failed reuse cannot leave orphaned or half-mapped objects.
 */
@Component
public class EvidenceFrameCopier {

  private static final Logger log = LoggerFactory.getLogger(EvidenceFrameCopier.class);
  static final String EVIDENCE_PREFIX = "evidence-frames";

  private final MinioUtils storage;

  public EvidenceFrameCopier(MinioUtils storage) {
    this.storage = storage;
  }

  public VideoContext copyForTarget(String targetSource, VideoContext sourceContext) {
    if (targetSource == null || targetSource.isBlank()) {
      throw new IllegalArgumentException("target source is required");
    }
    if (sourceContext == null) throw new IllegalArgumentException("source context is required");

    List<String> copied = new ArrayList<>();
    try {
      Map<String, String> remapped = new LinkedHashMap<>();
      List<VideoContext.VideoSegment> segments =
          sourceContext.segments().stream()
              .map(
                  segment ->
                      new VideoContext.VideoSegment(
                          segment.startMs(),
                          segment.endMs(),
                          segment.transcript(),
                          segment.ocrTexts(),
                          segment.evidenceFrames().stream()
                              .map(frame -> remap(frame, remapped, copied))
                              .toList(),
                          segment.frameRefs().stream()
                              .map(
                                  ref ->
                                      new VideoContext.FrameRef(
                                          remap(ref.source(), remapped, copied), ref.timestampMs()))
                              .toList(),
                          segment.transcriptCues()))
              .toList();
      return new VideoContext(targetSource, "", segments, sourceContext.visualsParsed());
    } catch (RuntimeException e) {
      rollback(copied);
      throw e;
    }
  }

  private String remap(String frame, Map<String, String> remapped, List<String> copied) {
    if (frame == null || !storage.isManagedFile(frame, EVIDENCE_PREFIX)) {
      // Not a real picture (legacy placeholder, local path or foreign URL). Keep the
      // metadata readable, but never advertise it as an evidence image.
      return frame;
    }
    return remapped.computeIfAbsent(
        frame,
        source -> {
          String target = storage.copyManagedFile(source, EVIDENCE_PREFIX);
          copied.add(target);
          return target;
        });
  }

  private void rollback(List<String> copied) {
    for (String object : copied) {
      try {
        storage.removeFile(object);
      } catch (RuntimeException cleanupError) {
        log.warn("evidence_frame_copy_rollback_failed object={}", object, cleanupError);
      }
    }
  }

  public void discard(VideoContext copied) {
    var refs = new java.util.HashSet<String>();
    for (var segment : copied.segments()) {
      refs.addAll(segment.evidenceFrames());
      segment.frameRefs().forEach(frame -> refs.add(frame.source()));
    }
    rollback(refs.stream().filter(ref -> storage.isManagedFile(ref, EVIDENCE_PREFIX)).toList());
  }
}
