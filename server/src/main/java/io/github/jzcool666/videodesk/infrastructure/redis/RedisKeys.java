// 给 Redis 业务键统一加前缀。找会话、进度和检查点时，要把这里的命名空间算进实际键名。
package io.github.jzcool666.videodesk.infrastructure.redis;

/** Namespace for Redis business keys. Database checkpoint fields are deliberately independent. */
public final class RedisKeys {
    public static final String PREFIX = "videodesk:";

    private RedisKeys() {}

    public static String key(String suffix) {
        return PREFIX + suffix;
    }
}
