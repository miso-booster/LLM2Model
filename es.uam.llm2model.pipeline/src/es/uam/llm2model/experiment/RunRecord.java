package es.uam.llm2model.experiment;

import java.util.List;

import es.uam.llm2model.pipeline.model.validator.ModelValidationResult;

/**
 * The result of a single pipeline execution: formats, prompt and response, validation results,
 * execution time, errors and LLM configuration.
 */
public class RunRecord {

    private final String id;

    private final String metamodelFormat;
    private final String modelFormat;

    private final String prompt;
    private final String response;

    // 1. Structural / parsing validity
    private final boolean isFormatValid;

    // 2. Task / rule-based correctness
    private final boolean meetsSpecification;

    // 3. Detailed rule evaluation results
    private final List<ModelValidationResult> modelValidationResults;

    private final int attempts;

    private final long durationMs;

    private final String errorMessage;
    private String errorDetails;

    private final String llmName;
    private final double temperature;
    private final Long inputTokens;
    private final Long outputTokens;
    private final Long totalTokens;

    public RunRecord(String id,
                     String metamodelFormat,
                     String modelFormat,
                     String prompt,
                     String response,
                     boolean isFormatValid,
                     boolean meetsSpecification,
                     List<ModelValidationResult> validationResults,
                     int attempts,
                     long durationMs,
                     String errorMessage,
                     String llmName,
                     double temperature) {

        this(id, metamodelFormat, modelFormat, prompt, response, isFormatValid,
            meetsSpecification, validationResults, attempts, durationMs, errorMessage,
            llmName, temperature, null, null, null);
    }

    public RunRecord(String id,
                     String metamodelFormat,
                     String modelFormat,
                     String prompt,
                     String response,
                     boolean isFormatValid,
                     boolean meetsSpecification,
                     List<ModelValidationResult> validationResults,
                     int attempts,
                     long durationMs,
                     String errorMessage,
                     String llmName,
                     double temperature,
                     Long inputTokens,
                     Long outputTokens,
                     Long totalTokens) {

        this.id = id;
        this.metamodelFormat = metamodelFormat;
        this.modelFormat = modelFormat;
        this.prompt = prompt;
        this.response = response;
        this.isFormatValid = isFormatValid;
        this.meetsSpecification = meetsSpecification;
        this.modelValidationResults = validationResults;
        this.attempts = attempts;
        this.durationMs = durationMs;
        this.errorMessage = errorMessage;
        this.llmName = llmName;
        this.temperature = temperature;
        this.inputTokens = inputTokens;
        this.outputTokens = outputTokens;
        this.totalTokens = totalTokens;
    }

    public String getId() {
        return id;
    }

    public String getMetamodelFormat() {
        return metamodelFormat;
    }

    public String getModelFormat() {
        return modelFormat;
    }

    public String getPrompt() {
        return prompt;
    }

    public String getResponse() {
        return response;
    }

    public boolean isFormatValid() {
        return isFormatValid;
    }

    public boolean isMeetsSpecification() {
        return meetsSpecification;
    }

    public List<ModelValidationResult> getValidationResults() {
        return modelValidationResults;
    }

    public int getAttempts() {
        return attempts;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    /** Full stack trace of the exception that made the run fail, or {@code null}. */
    public String getErrorDetails() {
        return errorDetails;
    }

    public void setErrorDetails(String errorDetails) {
        this.errorDetails = errorDetails;
    }

    public String getLlmName() {
        return llmName;
    }

    public double getTemperature() {
        return temperature;
    }

    public Long getInputTokens() {
        return inputTokens;
    }

    public Long getOutputTokens() {
        return outputTokens;
    }

    public Long getTotalTokens() {
        return totalTokens;
    }

    @Override
    public String toString() {

        StringBuilder sb = new StringBuilder();

        sb.append("RunRecord {\n")
          .append("\tid='").append(id).append("'\n")
          .append("\tisFormatValid=").append(isFormatValid).append("\n")
          .append("\tmeetsSpecification=").append(meetsSpecification).append("\n")
          .append("\tattempts=").append(attempts).append("\n")
          .append("\tdurationMs=").append(durationMs).append("\n")
          .append("\tinputTokens=").append(inputTokens).append("\n")
          .append("\toutputTokens=").append(outputTokens).append("\n")
          .append("\ttotalTokens=").append(totalTokens).append("\n")
          .append("\tllm='").append(llmName).append("'\n")
          .append("\ttemperature=").append(temperature).append("\n");

        if (errorMessage != null) {
            sb.append("\terror='").append(errorMessage).append("'\n");
        }

        // Validation results
        if (modelValidationResults != null && !modelValidationResults.isEmpty()) {
            sb.append("\tvalidationResults:\n");

            for (ModelValidationResult vr : modelValidationResults) {
                sb.append("\t\t")
                  .append(vr.getRuleName())
                  .append("\t| success=")
                  .append(vr.isSuccess())
                  .append("\t| ")
                  .append(vr.getMessage())
                  .append("\n");
            }
        }

        sb.append("}");

        return sb.toString();
    }

    public String toDetailedString() {
        return toString() +
            "\nPROMPT:\n" + prompt +
            "\nRESPONSE:\n" + response +
            "\nVALIDATION RESULTS:\n" + modelValidationResults;
    }
}
