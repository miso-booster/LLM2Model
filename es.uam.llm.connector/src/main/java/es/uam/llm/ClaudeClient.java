package es.uam.llm;

import java.time.Duration;

import dev.langchain4j.model.anthropic.AnthropicChatModel;

public class ClaudeClient extends LLMClient {

    /** Maximum output tokens, including reasoning (the langchain4j default is 1024). */
    private static final int MAX_TOKENS = 64000;

    public ClaudeClient(String apiKey, String modelName, double temperature, long timeOut) {
        this(apiKey, modelName, temperature, timeOut, null);
    }

    /** @param reasoning whether the model reasons before answering; null leaves the default of the provider */
    public ClaudeClient(String apiKey, String modelName, double temperature, long timeOut, Boolean reasoning) {
        super(builder(apiKey, modelName, temperature, timeOut, reasoning).build(), timeOut);
    }

    private static AnthropicChatModel.AnthropicChatModelBuilder builder(String apiKey, String modelName, double temperature, long timeOut, Boolean reasoning) {
        AnthropicChatModel.AnthropicChatModelBuilder builder = AnthropicChatModel.builder()
                .apiKey(apiKey)
                .modelName(modelName)
                .timeout(Duration.ofSeconds(timeOut))
                .maxTokens(MAX_TOKENS)
                .maxRetries(NO_RETRIES);
        if (Boolean.TRUE.equals(reasoning)) {
            // A temperature is not accepted with adaptive thinking
            return builder.thinkingType("adaptive");
        }
        if (reasoning != null) builder.thinkingType("disabled");
        return builder.temperature(temperature);
    }

	public ClaudeClient(String apiKey, String modelName, double temperature) {
        this(apiKey, modelName, temperature, TIME_OUT);
    }
}
