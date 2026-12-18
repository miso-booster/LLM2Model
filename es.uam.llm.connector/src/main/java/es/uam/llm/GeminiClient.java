package es.uam.llm;

import java.time.Duration;

import dev.langchain4j.model.googleai.GeminiThinkingConfig;
import dev.langchain4j.model.googleai.GoogleAiGeminiChatModel;

public class GeminiClient extends LLMClient {

	public GeminiClient(String apiKey, String modelName, double temperature, long timeOut) {
		this(apiKey, modelName, temperature, timeOut, null);
	}

	/**
	 * @param reasoning whether the model reasons before answering; null leaves the default of the provider
	 */
	public GeminiClient(String apiKey, String modelName, double temperature, long timeOut, Boolean reasoning) {
        super(GoogleAiGeminiChatModel.builder()
                .apiKey(apiKey)
                .modelName(modelName)
                .temperature(temperature)
                .timeout(Duration.ofSeconds(timeOut))
                .maxRetries(NO_RETRIES)
                .thinkingConfig(thinkingConfig(modelName, reasoning))
                .build(),
                timeOut
        );
    }

	private static GeminiThinkingConfig thinkingConfig(String modelName, Boolean reasoning) {
		if (reasoning == null) return null;
		// Gemini 2 sets a budget of tokens (-1: the model decides; 0: none) and later versions a level
		if (modelName.startsWith("gemini-2")) {
			return GeminiThinkingConfig.builder().thinkingBudget(reasoning ? -1 : 0).build();
		}
		return GeminiThinkingConfig.builder().thinkingLevel(reasoning ? "high" : "minimal").build();
	}

	public GeminiClient(String apiKey, String modelName, double temperature) {
        this(apiKey, modelName, temperature, TIME_OUT);
    }

}
