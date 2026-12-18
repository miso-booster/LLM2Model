package es.uam.llm;

import java.time.Duration;

import dev.langchain4j.model.mistralai.MistralAiChatModel;

public class MistralAIClient extends LLMClient {

    public MistralAIClient(String apiKey, String modelName, double temperature, long timeOut) {
        super(MistralAiChatModel.builder()
                .apiKey(apiKey)
                .modelName(modelName)
                .temperature(temperature)
                .timeout(Duration.ofSeconds(timeOut))
                .maxRetries(NO_RETRIES)
                .build(),
                timeOut
        );
    }
    
	public MistralAIClient(String apiKey, String modelName, double temperature) {
        this(apiKey, modelName, temperature, TIME_OUT);         
    }

}