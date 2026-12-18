package es.uam.llm2model.pipeline.model.validator;

/** The result of applying a validation rule to a generated model: whether it passed and a message. */
public class ModelValidationResult {

    private final String ruleName;
    private final boolean success;
    private final String message;

    /**
     * Creates a validation result.
     *
     * @param ruleName the name of the rule
     * @param success  whether the rule passed
     * @param message  additional information or error description
     */
    public ModelValidationResult(String ruleName, boolean success, String message) {
        this.ruleName = ruleName;
        this.success = success;
        this.message = message;
    }

    /**
     * Records the count error and the percentage deviations. Percentages are undefined for a zero target
     * with a nonzero actual count.
     */
    public static ModelValidationResult forCount(String ruleName, int expected, int actual) {
        long error = (long) actual - expected;
        Double deviation = expected == 0
            ? (actual == 0 ? Double.valueOf(0.0) : null)
            : Double.valueOf(100.0 * error / expected);
        String signed = deviation == null ? "N/A" : deviation + "%";
        String absolute = deviation == null ? "N/A" : Math.abs(deviation) + "%";
        return new ModelValidationResult(ruleName, actual == expected,
            "Expected " + expected + " got " + actual
            + "; count error=" + error
            + "; deviation=" + signed
            + "; absolute deviation=" + absolute);
    }

    /**
     * Returns the name of the validation rule.
     *
     * @return rule name
     */
    public String getRuleName() {
        return ruleName;
    }

    /** @return whether the rule passed */
    public boolean isSuccess() {
        return success;
    }

    /** @return the message of the result */
    public String getMessage() {
        return message;
    }

    /** @return the rule name, status and message */
    @Override
    public String toString() {
        return "ValidationResult{" +
                "ruleName='" + ruleName + '\'' +
                ", success=" + success +
                ", message='" + message + '\'' +
                '}';
    }
}
