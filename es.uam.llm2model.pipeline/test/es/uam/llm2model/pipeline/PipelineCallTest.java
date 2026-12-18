package es.uam.llm2model.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import dev.langchain4j.exception.RateLimitException;
import es.uam.llm.LLMClient;
import es.uam.llm.LLMResponse;

class PipelineCallTest {

    private static final long[] NO_WAITS = { 1, 1 };

    /** A client that fails its first calls with the given error, and then answers. */
    private static class FailingClient extends LLMClient {
        final AtomicInteger calls = new AtomicInteger();
        final RuntimeException error;
        final int failures;

        FailingClient(RuntimeException error, int failures) {
            super(null);
            this.error = error;
            this.failures = failures;
        }

        @Override
        public LLMResponse generateResponse(String prompt) {
            if (calls.incrementAndGet() <= failures) throw error;
            return new LLMResponse("the model", 1L, 2L, 3L);
        }
    }

    private static Pipeline.CallResult call(LLMClient client) {
        return Pipeline.call(new Pipeline.PreparedCall("id", "prompt", 0.0, client), NO_WAITS);
    }

    @Test
    void aCallWithoutProblemsTakesOneAttempt() {
        Pipeline.CallResult result = call(new FailingClient(null, 0));

        assertEquals("the model", result.response().text());
        assertEquals(1, result.attempts());
        assertNull(result.error());
    }

    @Test
    void aCallRejectedForTheRateLimitIsRepeated() {
        FailingClient client = new FailingClient(new RateLimitException("429"), 2);

        Pipeline.CallResult result = call(client);

        assertEquals("the model", result.response().text());
        assertEquals(3, result.attempts());
        assertEquals(3, client.calls.get());
        assertNull(result.error());
    }

    @Test
    void aRateLimitWrappedInAnotherExceptionIsAlsoRepeated() {
        FailingClient client = new FailingClient(new RuntimeException("failed", new RateLimitException("429")), 1);

        assertEquals("the model", call(client).response().text());
    }

    @Test
    void theRunFailsWhenTheRateLimitDoesNotEnd() {
        RateLimitException error = new RateLimitException("429");

        Pipeline.CallResult result = call(new FailingClient(error, 100));

        assertSame(error, result.error());
        assertEquals(3, result.attempts());
        assertNull(result.response().text());
    }

    @Test
    void anyOtherFailureIsNotRepeated() {
        RuntimeException error = new RuntimeException("request timed out");
        FailingClient client = new FailingClient(error, 1);

        Pipeline.CallResult result = call(client);

        assertSame(error, result.error());
        assertEquals(1, client.calls.get());
        assertEquals(1, result.attempts());
        assertNotNull(result.response());
    }

    @Test
    void aCancellationDuringTheWaitEndsTheCall() {
        RateLimitException error = new RateLimitException("429");
        FailingClient client = new FailingClient(error, 100);

        Thread.currentThread().interrupt();
        try {
            Pipeline.CallResult result = Pipeline.call(new Pipeline.PreparedCall("id", "prompt", 0.0, client), new long[] { 60_000 });

            assertSame(error, result.error());
            assertEquals(1, client.calls.get());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }
}
