package es.uam.llm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import dev.langchain4j.model.ModelProvider;
import dev.langchain4j.model.anthropic.AnthropicChatModel;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequestParameters;
import dev.langchain4j.model.googleai.GoogleAiGeminiChatModel;
import dev.langchain4j.model.mistralai.MistralAiChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;

import es.uam.llm.config.Config;

/**
 * {@link LLMProvider} creates the right client with the fake keys of src/test/resources/config.properties.
 * No request is sent.
 */
class LLMProviderTest {

    static Stream<Arguments> providers() {
        return Stream.of(
            Arguments.of(LLMProvider.OPENAI, OpenAIClient.class, OpenAiChatModel.class, ModelProvider.OPEN_AI),
            Arguments.of(LLMProvider.DEEPSEEK, DeepSeekClient.class, OpenAiChatModel.class, ModelProvider.OPEN_AI),
            Arguments.of(LLMProvider.GEMINI, GeminiClient.class, GoogleAiGeminiChatModel.class, ModelProvider.GOOGLE_AI_GEMINI),
            Arguments.of(LLMProvider.CLAUDE, ClaudeClient.class, AnthropicChatModel.class, ModelProvider.ANTHROPIC),
            Arguments.of(LLMProvider.MISTRAL, MistralAIClient.class, MistralAiChatModel.class, ModelProvider.MISTRAL_AI));
    }

    private static ChatRequestParameters parameters(LLMClient client) {
        return client.model.defaultRequestParameters();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("providers")
    void createsTheClientOfEachProvider(LLMProvider provider, Class<? extends LLMClient> clientClass,
            Class<? extends ChatModel> modelClass, ModelProvider modelProvider) {
        LLMClient client = provider.createClient("named-model");

        assertInstanceOf(clientClass, client);
        assertInstanceOf(modelClass, client.model);
        assertEquals(modelProvider, client.model.provider());
        assertEquals("named-model", parameters(client).modelName());
        assertEquals(LLMProvider.DEFAULT_TEMPERATURE, parameters(client).temperature());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("providers")
    void usesTheGivenTemperature(LLMProvider provider, Class<? extends LLMClient> clientClass,
            Class<? extends ChatModel> modelClass, ModelProvider modelProvider) {
        LLMClient client = provider.createClient("other-model", 0.9);

        assertEquals("other-model", parameters(client).modelName());
        assertEquals(0.9, parameters(client).temperature());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("providers")
    void aNullTemperatureUsesTheDefault(LLMProvider provider, Class<? extends LLMClient> clientClass,
            Class<? extends ChatModel> modelClass, ModelProvider modelProvider) {
        LLMClient client = provider.createClient("named-model", null);

        assertEquals(LLMProvider.DEFAULT_TEMPERATURE, parameters(client).temperature());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("providers")
    void aModelNameIsRequired(LLMProvider provider, Class<? extends LLMClient> clientClass,
            Class<? extends ChatModel> modelClass, ModelProvider modelProvider) {
        assertThrows(IllegalArgumentException.class, () -> provider.createClient(null, 0.0));
        assertThrows(IllegalArgumentException.class, () -> provider.createClient(" "));
    }

    @Test
    void readsTheTestConfigurationNotTheRealOne() {
        assertEquals("test-openai-key", Config.getInstance().getApiKey("openai.api.key"));
    }

    @Test
    void missingOrEmptyPropertiesAreReported() {
        assertThrows(IllegalStateException.class, () -> Config.getInstance().getApiKey("unknown.api.key"));
        assertThrows(IllegalStateException.class, () -> Config.getInstance().getApiKey("empty.property"));
    }
}
