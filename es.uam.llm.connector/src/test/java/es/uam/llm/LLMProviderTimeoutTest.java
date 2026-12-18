package es.uam.llm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mockConstruction;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedConstruction;

/**
 * Every provider passes the timeout of {@link LLMProvider#withTimeout(int)} to its client.
 * The client constructions are intercepted with Mockito.
 */
class LLMProviderTimeoutTest {

    /** Default timeout of LLMProvider, restored after each test. */
    private static final int DEFAULT_TIMEOUT = 60;

    @AfterEach
    void restoreDefaultTimeout() {
        LLMProvider.withTimeout(DEFAULT_TIMEOUT);
    }

    static Stream<Arguments> providers() {
        return Stream.of(
            Arguments.of(LLMProvider.OPENAI, OpenAIClient.class),
            Arguments.of(LLMProvider.DEEPSEEK, DeepSeekClient.class),
            Arguments.of(LLMProvider.GEMINI, GeminiClient.class),
            Arguments.of(LLMProvider.CLAUDE, ClaudeClient.class),
            Arguments.of(LLMProvider.MISTRAL, MistralAIClient.class));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("providers")
    void passesTheConfiguredTimeoutToTheClient(LLMProvider provider, Class<? extends LLMClient> clientClass) {
        LLMProvider.withTimeout(180);

        List<Object> expected = new ArrayList<>(List.of("test-" + provider.name().toLowerCase() + "-key", "named-model", 0.25, 180L));
        if (provider != LLMProvider.MISTRAL) expected.add(null);	// the reasoning flag, left to the provider's default
        try (MockedConstruction<? extends LLMClient> constructions = mockConstruction(clientClass, (mock, context) ->
                assertEquals(expected, context.arguments()))) {
            provider.createClient("named-model", 0.25);
            assertEquals(1, constructions.constructed().size());
        }
    }
}
