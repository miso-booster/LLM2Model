package es.uam.llm;

import java.time.Duration;

import dev.langchain4j.model.openai.OpenAiChatModel;

public class DeepSeekClient extends LLMClient {

    /** Maximum output tokens allowed by the API (384K), including reasoning. */
    private static final int MAX_TOKENS = 393216;

    public DeepSeekClient(String apiKey, String modelName, double temperature, long timeOut) {
        this(apiKey, modelName, temperature, timeOut, null);
    }

    /**
     * @param reasoning whether the model reasons before answering; null leaves the default of the provider
     */
    public DeepSeekClient(String apiKey, String modelName, double temperature, long timeOut, Boolean reasoning) {

        super(OpenAiChatModel.builder()
    	        .baseUrl("https://api.deepseek.com/v1")
    	        .apiKey(apiKey)
    	        .modelName(modelName)
    	        .timeout(Duration.ofSeconds(timeOut))
    	        .maxRetries(NO_RETRIES)
    	        .temperature(temperature)
    	        .maxTokens(MAX_TOKENS)
    	        .reasoningEffort(reasoning == null ? null : reasoning ? "high" : "none")
    	        .build(),
    	        timeOut
        );
    }

	public DeepSeekClient(String apiKey, String modelName, double temperature) {
        this(apiKey, modelName, temperature, TIME_OUT);
    }


}
