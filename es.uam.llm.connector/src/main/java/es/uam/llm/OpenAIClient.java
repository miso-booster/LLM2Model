package es.uam.llm;

import java.time.Duration;

import dev.langchain4j.model.openai.OpenAiChatModel;

public class OpenAIClient extends LLMClient {
	public OpenAIClient(String apiKey, String modelName, double temperature) {
        this(apiKey, modelName, temperature, TIME_OUT);
    }

    public OpenAIClient(String apiKey, String modelName, double temperature, long timeOut) {
    	this(apiKey, modelName, temperature, timeOut, null);
    }

    /** @param reasoning whether the model reasons before answering; null leaves the default of the provider */
    public OpenAIClient(String apiKey, String modelName, double temperature, long timeOut, Boolean reasoning) {
    	 super(OpenAiChatModel.builder()
                 .apiKey(apiKey)
                 .modelName(modelName)
                 // These models only accept a temperature without reasoning
                 .temperature(Boolean.TRUE.equals(reasoning) && hasReasoningEffort(modelName) ? null : Double.valueOf(temperature))
                 .timeout(Duration.ofSeconds(timeOut))
                 .maxRetries(NO_RETRIES)
                 .reasoningEffort(reasoningEffort(modelName, reasoning))
                 .build(),
                 timeOut
         );
    }

    private static boolean hasReasoningEffort(String modelName) {
    	return modelName.matches("(gpt-5|o\\d).*");
    }

    private static String reasoningEffort(String modelName, Boolean reasoning) {
    	if (reasoning == null || !hasReasoningEffort(modelName)) return null;
    	if (reasoning) return "medium";
    	// Before gpt-5.1, a model cannot stop reasoning: minimal is the lowest effort
    	return modelName.startsWith("gpt-5.") ? "none" : "minimal";
    }

}
