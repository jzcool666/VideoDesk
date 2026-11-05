package io.github.jzcool666.videodesk.config;

import io.github.jzcool666.videodesk.consumer.VideoAnalysisConsumer;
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
