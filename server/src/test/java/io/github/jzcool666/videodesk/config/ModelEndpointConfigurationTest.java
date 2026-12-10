// 给文本、语音和嵌入模型设置不同地址，检查修改其中一个配置会不会误改其他服务。
package io.github.jzcool666.videodesk.config;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.mock.env.MockEnvironment;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ModelEndpointConfigurationTest {
    private MockEnvironment environment() throws IOException {
        MockEnvironment environment = new MockEnvironment();
        environment.getPropertySources().addLast(new PropertiesPropertySource(
                "application", PropertiesLoaderUtils.loadProperties(
                        new ClassPathResource("application.properties"))));
        return environment;
    }

    @Test
    void changingTextProviderDoesNotRedirectSpeechOrEmbeddings() throws Exception {
        MockEnvironment environment = environment()
                .withProperty("LLM_BASE_URL", "https://text.example/v1")
                .withProperty("LLM_API_KEY", "test-text-key")
                .withProperty("SILICONFLOW_API_KEY", "test-legacy-key");

        assertEquals("https://text.example/v1", environment.getProperty("ai.deepseek.base-url"));
        assertEquals("test-text-key", environment.getProperty("ai.deepseek.api-key"));
        assertEquals("https://api.siliconflow.cn/v1", environment.getProperty("ai.embedding.base-url"));
        assertEquals("test-legacy-key", environment.getProperty("ai.embedding.api-key"));
        assertEquals("test-legacy-key", environment.getProperty("ai.asr.api-key"));
    }

    @Test
    void threeProvidersCanHaveSeparateCredentialsAndAddresses() throws Exception {
        MockEnvironment environment = environment()
                .withProperty("LLM_BASE_URL", "https://text.example/v1")
                .withProperty("LLM_API_KEY", "test-text-key")
                .withProperty("ASR_URL", "https://speech.example/v1/audio/transcriptions")
                .withProperty("ASR_API_KEY", "test-speech-key")
                .withProperty("EMBEDDING_BASE_URL", "https://vectors.example/v1")
                .withProperty("EMBEDDING_API_KEY", "test-vector-key");

        assertEquals("test-text-key", environment.getProperty("ai.deepseek.api-key"));
        assertEquals("test-speech-key", environment.getProperty("ai.asr.api-key"));
        assertEquals("https://speech.example/v1/audio/transcriptions", environment.getProperty("ai.asr.url"));
        assertEquals("test-vector-key", environment.getProperty("ai.embedding.api-key"));
        assertEquals("https://vectors.example/v1", environment.getProperty("ai.embedding.base-url"));
    }

    @Test
    void originalSiliconFlowConfigurationRemainsSupported() throws Exception {
        MockEnvironment environment = environment()
                .withProperty("SILICONFLOW_BASE_URL", "https://legacy.example/v1")
                .withProperty("SILICONFLOW_API_KEY", "test-legacy-key");

        assertEquals("https://legacy.example/v1", environment.getProperty("ai.deepseek.base-url"));
        assertEquals("https://legacy.example/v1", environment.getProperty("ai.embedding.base-url"));
        assertEquals("test-legacy-key", environment.getProperty("ai.deepseek.api-key"));
        assertEquals("test-legacy-key", environment.getProperty("ai.embedding.api-key"));
        assertEquals("test-legacy-key", environment.getProperty("ai.asr.api-key"));
    }
}
