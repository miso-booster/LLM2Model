package es.uam.llm;

/** The whole answer of an LLM call did not arrive within its time limit. */
public class LLMTimeoutException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public LLMTimeoutException(long timeoutSeconds) {
        super("request timed out: no complete answer in " + timeoutSeconds + " s");
    }
}
