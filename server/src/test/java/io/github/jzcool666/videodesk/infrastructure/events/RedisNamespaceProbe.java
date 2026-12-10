// 连接测试用 Redis 检验命名空间和事件传递。它有单独的 main 入口，可配合外层验收脚本阅读。
package io.github.jzcool666.videodesk.infrastructure.events;

import io.github.jzcool666.videodesk.config.TaskEventRedisConfig;
import io.github.jzcool666.videodesk.identity.AuthService;
import io.github.jzcool666.videodesk.dto.TaskStage;
import io.github.jzcool666.videodesk.dto.TaskStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Invoked only by check-identity-runtime.py against its disposable Redis container. */
public final class RedisNamespaceProbe {
    public static void main(String[] args) throws Exception {
        if (!"--isolated-fixture".equals(args.length == 1 ? args[0] : "")) {
            throw new IllegalArgumentException("Requires an isolated fixture");
        }
        var config = new RedisStandaloneConfiguration(System.getenv("REDIS_HOST"),
                Integer.parseInt(System.getenv("REDIS_PORT")));
        config.setPassword(System.getenv("REDIS_PASSWORD"));
        var factory = new LettuceConnectionFactory(config);
        factory.afterPropertiesSet();
        factory.start();
        var redis = new StringRedisTemplate(factory);
        var received = new CountDownLatch(1);
        var json = new ObjectMapper();
        var listener = new TaskEventService(redis, json, null) {
            @Override public void onMessage(Message message, byte[] pattern) {
                if (new String(message.getChannel(), StandardCharsets.UTF_8).equals("videodesk:task-events")
                        && new String(message.getBody(), StandardCharsets.UTF_8).contains("VideoDesk namespace probe")) {
                    super.onMessage(message, pattern);
                    received.countDown();
                }
            }
        };
        var container = new TaskEventRedisConfig().taskEventListenerContainer(factory, listener);
        try {
            var auth = new AuthService(redis, null);
            if (!Long.valueOf(7).equals(auth.resolveUser("Bearer videodesk-namespace-fixture-token-000000"))) {
                throw new AssertionError("Migrated login session is unreadable");
            }
            container.afterPropertiesSet();
            container.start();
            var publisher = new TaskEventService(redis, json, null);
            publisher.publishTranscription(7L, TaskStatus.completed("VideoDesk namespace probe"), TaskStage.COMPLETED);
            if (!received.await(10, TimeUnit.SECONDS)) throw new AssertionError("Redis event channel did not deliver");
            System.out.println("PASS migrated session and VideoDesk publisher/subscriber channel");
        } finally {
            container.stop();
            container.destroy();
            factory.destroy();
        }
    }
}
