// 将消息监听器的默认名称与应用配置对照。名称不一致时生产方和消费方可能看见不同的队列。
package io.github.jzcool666.videodesk.config;

import io.github.jzcool666.videodesk.analysis.VideoAnalysisConsumer;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.junit.jupiter.api.Test;
import java.util.Properties;
import static org.junit.jupiter.api.Assertions.*;

class ProjectIdentityConfigurationTest {
    @Test void listenerFallbacksStayAlignedWithApplicationResourceNames() throws Exception {
        var properties = new Properties();
        try (var input = getClass().getResourceAsStream("/application.properties")) {
            assertNotNull(input);
            properties.load(input);
        }
        var listener = VideoAnalysisConsumer.class.getAnnotation(RocketMQMessageListener.class);
        assertEquals(defaultValue(properties.getProperty("rocketmq.consumer.group")), defaultValue(listener.consumerGroup()));
        assertEquals(defaultValue(properties.getProperty("rocketmq.topic.video-analysis")), defaultValue(listener.topic()));
        assertTrue(defaultValue(listener.consumerGroup()).startsWith("videodesk-"));
        assertTrue(defaultValue(listener.topic()).startsWith("videodesk-"));
    }

    private String defaultValue(String placeholder) {
        return placeholder.substring(placeholder.indexOf(':') + 1, placeholder.length() - 1);
    }
}
