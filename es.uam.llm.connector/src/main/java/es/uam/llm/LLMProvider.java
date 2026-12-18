package es.uam.llm;

import es.uam.llm.config.Config;

public enum LLMProvider {

    OPENAI {
		@Override
		public LLMClient createClient(String modelName, Double temperature, Boolean reasoning) {
        	requireModelName(modelName);
        	if (temperature == null) temperature = DEFAULT_TEMPERATURE;
            return new OpenAIClient(getApiKey(), modelName, temperature, timeout, reasoning);
		}
    },
    DEEPSEEK {
        @Override
        public LLMClient createClient(String modelName, Double temperature, Boolean reasoning) {
        	requireModelName(modelName);
        	if (temperature == null) temperature = DEFAULT_TEMPERATURE;
            return new DeepSeekClient(getApiKey(), modelName, temperature, timeout, reasoning);
        }
    },
    GEMINI {
        @Override
        public LLMClient createClient(String modelName, Double temperature, Boolean reasoning) {
        	requireModelName(modelName);
        	if (temperature == null) temperature = DEFAULT_TEMPERATURE;
            return new GeminiClient(getApiKey(), modelName, temperature, timeout, reasoning);
        }
    },
    CLAUDE {
        @Override
        public LLMClient createClient(String modelName, Double temperature, Boolean reasoning) {
        	requireModelName(modelName);
        	if (temperature == null) temperature = DEFAULT_TEMPERATURE;
            return new ClaudeClient(getApiKey(), modelName, temperature, timeout, reasoning);
        }
    },
    MISTRAL {
        @Override
        public LLMClient createClient(String modelName, Double temperature, Boolean reasoning) {
        	requireModelName(modelName);
        	if (temperature == null) temperature = DEFAULT_TEMPERATURE;
        	// The Mistral API has no option for reasoning: it depends on the model
            return new MistralAIClient(getApiKey(), modelName, temperature, timeout);
        }
    };
	
	/** Temperature used when none is given. */
	public static final double DEFAULT_TEMPERATURE = 0.0;

	private static int timeout = 60; // default timeout of 60 seconds
	
	public static void withTimeout(int time) {
		LLMProvider.timeout = time;
	}

	private String getProvider() {
        return name().toLowerCase();
    }

    protected static void requireModelName(String modelName) {
        if (modelName == null || modelName.isBlank()) throw new IllegalArgumentException("A model name is required");
    }

    protected String getApiKey() {
        String key = getProvider() + ".api.key";
        return Config.getInstance().getApiKey(key);
    }

    public LLMClient createClient(String modelName) {
        return createClient(modelName, DEFAULT_TEMPERATURE);
    }
    
    public LLMClient createClient(String modelName, Double temperature) {
        return createClient(modelName, temperature, null);
    }

    /**
     * @param reasoning whether the model reasons before answering; null leaves the default of the provider
     */
    public abstract LLMClient createClient(String modelName, Double temperature, Boolean reasoning);
}