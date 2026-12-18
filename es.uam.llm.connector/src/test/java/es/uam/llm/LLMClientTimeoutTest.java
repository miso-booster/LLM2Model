package es.uam.llm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.exception.RateLimitException;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.TokenUsage;

/** The timeout of a client limits the whole call. No call reaches a provider. */
@Timeout(30)
class LLMClientTimeoutTest {

    private static LLMClient client(long timeoutSeconds, Supplier<ChatResponse> answer) {
        ChatModel model = new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                return answer.get();
            }
        };
        return new LLMClient(model, timeoutSeconds) { };
    }

    private static ChatResponse answer(String text) {
        return ChatResponse.builder().aiMessage(AiMessage.from(text)).tokenUsage(new TokenUsage(3, 5)).build();
    }

    @Test
    void anAnswerThatDoesNotEndInTimeIsAbandoned() throws InterruptedException {
        CountDownLatch abandoned = new CountDownLatch(1);
        LLMClient client = client(1, () -> {
            try {
                Thread.sleep(20_000);
            } catch (InterruptedException e) {
                abandoned.countDown();
            }
            return answer("too late");
        });

        long start = System.nanoTime();
        LLMTimeoutException e = assertThrows(LLMTimeoutException.class, () -> client.generateResponse("prompt"));
        long seconds = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - start);

        assertTrue(seconds < 5, "took " + seconds + " s");
        assertTrue(e.getMessage().startsWith("request timed out"), e.getMessage());
        assertTrue(abandoned.await(5, TimeUnit.SECONDS), "the call in progress must be interrupted");
    }

    @Test
    void anAnswerInTimeIsReturnedWithItsUsage() {
        LLMResponse response = client(5, () -> answer("model")).generateResponse("prompt");

        assertEquals("model", response.text());
        assertEquals(3L, response.inputTokens());
        assertEquals(5L, response.outputTokens());
    }

    @Test
    void aFailureOfTheProviderKeepsItsType() {
        RateLimitException limit = new RateLimitException("429");

        RuntimeException e = assertThrows(RuntimeException.class, () -> client(5, () -> { throw limit; }).generateResponse("prompt"));

        assertSame(limit, e);
        assertTrue(LLMClient.isRateLimit(e));
    }

    @Test
    void anInterruptionStopsTheWaitAndKeepsTheFlag() {
        LLMClient client = client(10, () -> {
            try {
                Thread.sleep(20_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return answer("too late");
        });
        Thread.currentThread().interrupt();
        try {
            assertThrows(CancellationException.class, () -> client.generateResponse("prompt"));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void withoutATimeoutTheCallRunsInTheCallerThread() {
        Thread caller = Thread.currentThread();
        Thread[] used = new Thread[1];

        client(0, () -> { used[0] = Thread.currentThread(); return answer("model"); }).generateResponse("prompt");

        assertSame(caller, used[0]);
    }
}
