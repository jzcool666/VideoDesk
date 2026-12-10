// 读取原始解析资料的边界。研究和阅读模块只需 mediaId，底层检查点怎样存取由实现决定。
package io.github.jzcool666.videodesk.parsing;

/**
 * Read boundary for canonical parsed media. Returns {@code null} when the media record has not been
 * parsed yet; it never triggers a paid reparse.
 */
public interface ParsedMediaReader {
  ParsedMedia read(Long mediaId);
}
