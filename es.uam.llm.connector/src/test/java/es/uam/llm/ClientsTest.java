package es.uam.llm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.reflect.Field;

import org.junit.jupiter.api.Test;

import dev.langchain4j.model.anthropic.AnthropicChatModel;
import dev.langchain4j.model.googleai.GoogleAiGeminiChatModel;
import dev.langchain4j.model.mistralai.MistralAiChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiChatRequestParameters;

/** The constructors of each client configure the langchain4j model (nothing is sent). */
class ClientsTest {

    private static void assertConfigured(LLMClient client, Class<?> modelClass, String modelName, double temperature) {
        assertInstanceOf(modelClass, client.model);
        assertEquals(modelName, client.model.defaultRequestParameters().modelName());
        assertEquals(temperature, client.model.defaultRequestParameters().temperature());
        assertEquals(0, maxRetries(client.model), "the timeout must limit the whole call");
    }

    /** The langchain4j models do not expose their number of retries (Gemini calls it maximumRetries). */
    private static int maxRetries(Object model) {
        for (Class<?> c = model.getClass(); c != null; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (!field.getName().equals("maxRetries") && !field.getName().equals("maximumRetries")) continue;
                try {
                    field.setAccessible(true);
                    return ((Number) field.get(model)).intValue();
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            }
        }
        throw new AssertionError("no field with the retries in " + model.getClass());
    }

    private static String reasoningEffort(LLMClient client) {
        return ((OpenAiChatRequestParameters) client.model.defaultRequestParameters()).reasoningEffort();
    }

    @Test
    void deepSeekSendsItsReasoningOnlyIfItIsSet() {
        assertEquals("high", reasoningEffort(new DeepSeekClient("key", "deepseek-x", 0.0, 5, true)));
        assertEquals("none", reasoningEffort(new DeepSeekClient("key", "deepseek-x", 0.0, 5, false)));
        assertNull(reasoningEffort(new DeepSeekClient("key", "deepseek-x", 0.0, 5, null)));
    }

    @Test
    void deepSeekDoesNotDependOnTheDefaultOutputLimit() {
        for (Boolean reasoning : new Boolean[] { true, false, null }) {
            assertEquals(393216, new DeepSeekClient("key", "deepseek-x", 0.0, 5, reasoning).model.defaultRequestParameters().maxOutputTokens());
        }
    }

    @Test
    void openAiSendsItsReasoningOnlyToTheModelsThatHaveIt() {
        assertEquals("none", reasoningEffort(new OpenAIClient("key", "gpt-5.4", 0.0, 5, false)));
        assertEquals("minimal", reasoningEffort(new OpenAIClient("key", "gpt-5-mini", 0.0, 5, false)));
        assertEquals("medium", reasoningEffort(new OpenAIClient("key", "gpt-5.4", 0.0, 5, true)));
        assertNull(reasoningEffort(new OpenAIClient("key", "gpt-5.4", 0.0, 5, null)));
        assertNull(reasoningEffort(new OpenAIClient("key", "gpt-4o-mini", 0.0, 5, true)));
    }

    @Test
    void openAiOnlySendsATemperatureWithoutReasoning() {
        assertNull(new OpenAIClient("key", "gpt-5.4", 0.0, 5, true).model.defaultRequestParameters().temperature());
        assertEquals(0.0, new OpenAIClient("key", "gpt-5.4", 0.0, 5, false).model.defaultRequestParameters().temperature());
        assertEquals(0.0, new OpenAIClient("key", "gpt-4o-mini", 0.0, 5, true).model.defaultRequestParameters().temperature());
    }

    @Test
    void claudeDoesNotDependOnTheDefaultOutputLimit() {
        for (Boolean reasoning : new Boolean[] { true, false, null }) {
            assertEquals(64000, new ClaudeClient("key", "claude-x", 0.0, 5, reasoning).model.defaultRequestParameters().maxOutputTokens());
        }
    }

    @Test
    void claudeOnlySendsATemperatureWithoutReasoning() {
        assertNull(new ClaudeClient("key", "claude-x", 0.5, 5, true).model.defaultRequestParameters().temperature());
        assertEquals(0.5, new ClaudeClient("key", "claude-x", 0.5, 5, false).model.defaultRequestParameters().temperature());
    }

    @Test
    void everyProviderAcceptsAReasoning() {
        for (LLMProvider provider : LLMProvider.values()) {
            assertInstanceOf(LLMClient.class, provider.createClient("named-model", 0.0, true));
            assertInstanceOf(LLMClient.class, provider.createClient("named-model", 0.0, false));
        }
    }

    @Test
    void openAi() {
        assertConfigured(new OpenAIClient("key", "gpt-x", 0.2), OpenAiChatModel.class, "gpt-x", 0.2);
        assertConfigured(new OpenAIClient("key", "gpt-y", 0.0, 5), OpenAiChatModel.class, "gpt-y", 0.0);
    }

    @Test
    void deepSeekUsesTheOpenAiProtocol() {
        assertConfigured(new DeepSeekClient("key", "deepseek-x", 0.3), OpenAiChatModel.class, "deepseek-x", 0.3);
        assertConfigured(new DeepSeekClient("key", "deepseek-y", 1.0, 5), OpenAiChatModel.class, "deepseek-y", 1.0);
    }

    @Test
    void gemini() {
        assertConfigured(new GeminiClient("key", "gemini-x", 0.4), GoogleAiGeminiChatModel.class, "gemini-x", 0.4);
        assertConfigured(new GeminiClient("key", "gemini-y", 0.0, 5), GoogleAiGeminiChatModel.class, "gemini-y", 0.0);
    }

    @Test
    void claude() {
        assertConfigured(new ClaudeClient("key", "claude-x", 0.5), AnthropicChatModel.class, "claude-x", 0.5);
        assertConfigured(new ClaudeClient("key", "claude-y", 0.0, 5), AnthropicChatModel.class, "claude-y", 0.0);
    }

    @Test
    void mistral() {
        assertConfigured(new MistralAIClient("key", "mistral-x", 0.6), MistralAiChatModel.class, "mistral-x", 0.6);
        assertConfigured(new MistralAIClient("key", "mistral-y", 0.0, 5), MistralAiChatModel.class, "mistral-y", 0.0);
    }
}
