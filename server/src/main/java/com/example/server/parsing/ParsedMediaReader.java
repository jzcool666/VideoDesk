package com.example.server.parsing;

/**
 * Read boundary for canonical parsed media. Returns {@code null} when the media record has not
 * been parsed yet; it never triggers a paid reparse.
 */
public interface ParsedMediaReader {
    ParsedMedia read(Long mediaId);
}
