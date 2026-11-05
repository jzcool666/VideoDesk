package io.github.jzcool666.videodesk.parsing;

import io.github.jzcool666.videodesk.dto.VideoContext;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * Stable identity for one parsed source.
 *
 * <p>The digest deliberately serializes the same {@link VideoContext} shape that the legacy
 * checkpoint already stored (with an empty goal), so every existing {@code sourceVersion}
 * exposed by the reading page keeps its exact value after this refactor. Legacy rows remain
 * readable and do not need a paid migration.
 */
public final class SourceVersions {

    private static final ObjectMapper JSON = new ObjectMapper();

    private SourceVersions() {
    }

    public static String of(VideoContext context) {
        if (context == null) throw new IllegalArgumentException("context is required");
        return of(context.source(), context.segments());
    }

    public static String of(String source, List<VideoContext.VideoSegment> segments) {
        try {
            // Stored contexts always carry an empty goal; normalizing here keeps the digest
            // identical whether the caller carried a goal or not.
            VideoContext canonical = new VideoContext(source, "", segments);
            return digest(JSON.writeValueAsString(canonical));
        } catch (Exception e) {
            throw new IllegalStateException("无法计算解析版本", e);
        }
    }

    public static String digest(String source) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(source.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
