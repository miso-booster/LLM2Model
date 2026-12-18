package es.uam.llm;

import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import dev.langchain4j.exception.RateLimitException;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.TokenUsage;

public abstract class LLMClient {
    protected final ChatModel model;
    protected static final long TIME_OUT = 60;	// default timeout of 60 seconds
    /** Without retries, the timeout limits the whole call: langchain4j would apply it to up to 3 attempts. */
    protected static final int NO_RETRIES = 0;

    /** The threads of the calls with a time limit, which are abandoned when it runs out. */
    private static final AtomicInteger CALL_NUMBER = new AtomicInteger();
    private static final ExecutorService CALLS = Executors.newCachedThreadPool(task -> {
        Thread thread = new Thread(task, "llm-http-" + CALL_NUMBER.incrementAndGet());
        thread.setDaemon(true);
        return thread;
    });

    /** The time limit of a whole call, or 0 for none. */
    private final long timeoutSeconds;

    protected LLMClient(ChatModel model) {
        this(model, 0);
    }

    /** @param timeoutSeconds the time limit of a whole call, until the whole answer arrives, or 0 for none */
    protected LLMClient(ChatModel model, long timeoutSeconds) {
        this.model = model;
        this.timeoutSeconds = timeoutSeconds;
    }

    /**
     * @return the answer of the LLM, with its token usage
     * @throws LLMTimeoutException if the whole answer does not arrive within the time limit
     * @throws CancellationException if the thread is interrupted while waiting
     */
    public LLMResponse generateResponse(String prompt) {
        if (timeoutSeconds <= 0) return chat(prompt);
        Future<LLMResponse> answer = CALLS.submit(() -> chat(prompt));
        try {
            return answer.get(timeoutSeconds, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            answer.cancel(true);
            throw new LLMTimeoutException(timeoutSeconds);
        } catch (InterruptedException e) {
            answer.cancel(true);
            Thread.currentThread().interrupt();
            throw new CancellationException("LLM call interrupted");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new IllegalStateException(cause);
        }
    }

    private LLMResponse chat(String prompt) {
        ChatResponse response = model.chat(UserMessage.from(prompt));
        TokenUsage usage = response.tokenUsage();
        return new LLMResponse(response.aiMessage().text(),
            usage == null ? null : asLong(usage.inputTokenCount()),
            usage == null ? null : asLong(usage.outputTokenCount()),
            usage == null ? null : asLong(usage.totalTokenCount()));
    }

    /** Whether a failed call was rejected by the provider for its rate limit (HTTP 429). */
    public static boolean isRateLimit(Throwable error) {
        for (Throwable e = error; e != null; e = e.getCause() == e ? null : e.getCause()) {
            if (e instanceof RateLimitException) return true;
        }
        return false;
    }

    private static Long asLong(Integer value) {
        return value == null ? null : value.longValue();
    }

}
