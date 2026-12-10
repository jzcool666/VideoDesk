// 写入解析结果时同时提交预期旧版本。调用方依据 SaveOutcome 判断自己生成的结果是否仍然有效。
package io.github.jzcool666.videodesk.parsing;

import io.github.jzcool666.videodesk.dto.VideoContext;

/** Write boundary for parsed media with an optimistic captured-version guard. */
public interface ParsedMediaStore extends ParsedMediaReader {

  enum SaveOutcome {
    /** The context was written. */
    SAVED,
    /** An identical context was already stored; nothing changed. */
    UNCHANGED,
    /** A concurrent writer changed the captured version; the caller must not overwrite it. */
    STALE
  }

  /**
   * Persists {@code context} only when the stored source version still equals {@code
   * expectedSourceVersion} (or both are absent for a first build).
   */
  SaveOutcome save(Long mediaId, VideoContext context, String expectedSourceVersion);

  void delete(Long mediaId);
}
