package io.github.jzcool666.videodesk.infrastructure.redis;

/** Namespace for Redis business keys. Database checkpoint fields are deliberately independent. */
public final class RedisKeys {
    public static final String PREFIX = "videodesk:";

    private RedisKeys() {}

    public static String key(String suffix) {
        return PREFIX + suffix;
    }
}
