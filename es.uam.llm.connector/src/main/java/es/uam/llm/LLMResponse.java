package es.uam.llm;

/** Response text and provider usage; null counts mean usage was not reported. */
public record LLMResponse(String text, Long inputTokens, Long outputTokens, Long totalTokens) {
}
