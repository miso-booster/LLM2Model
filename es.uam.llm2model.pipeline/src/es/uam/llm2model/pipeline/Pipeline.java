package es.uam.llm2model.pipeline;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.List;
import java.util.function.Consumer;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;

import es.uam.llm.LLMClient;
import es.uam.llm.LLMProvider;
import es.uam.llm.LLMResponse;
import es.uam.llm2model.experiment.ErrorSummary;
import es.uam.llm2model.experiment.ExperimentTracker;
import es.uam.llm2model.experiment.RunRecord;
import es.uam.llm2model.pipeline.extractor.Extractor;
import es.uam.llm2model.pipeline.extractor.ExtractorFactory;
import es.uam.llm2model.pipeline.format.RepresentationFormat;
import es.uam.llm2model.pipeline.formatter.Formatter;
import es.uam.llm2model.pipeline.formatter.FormatterFactory;
import es.uam.llm2model.pipeline.model.validator.ModelConformance;
import es.uam.llm2model.pipeline.model.validator.ReferenceCheck;
import es.uam.llm2model.pipeline.model.validator.ModelValidationEngine;
import es.uam.llm2model.pipeline.model.validator.ModelValidationRule;
import es.uam.llm2model.pipeline.model.validator.ModelValidationResult;
import es.uam.llm2model.pipeline.format.validator.FormatValidator;
import es.uam.llm2model.pipeline.format.validator.FormatValidatorFactory;
/**
 * Generates an EMF model from a metamodel with an LLM:
 * <ol>
 * <li>serializes the metamodel with a {@link Formatter};</li>
 * <li>builds the prompt;</li>
 * <li>calls the {@link LLMClient};</li>
 * <li>validates the response with a {@link FormatValidator};</li>
 * <li>extracts the model with an {@link Extractor}.</li>
 * </ol>
 */
public class Pipeline {

    /** The waits before repeating a call rejected for the rate limit. */
    private static final long[] RATE_LIMIT_WAITS_MS = { 5_000, 15_000, 30_000, 60_000, 120_000 };

    /** Serializes the metamodel. */
    protected Formatter metamodelFormatter;

    /** Extracts the generated model. */
    protected Extractor modelExtractor;

    /** Validates the generated model before extraction. */
    protected FormatValidator formatModelValidator;

    /**
     * LLM Provider responsible for generating model instances from prompts.
     */
    protected LLMProvider llmProvider;

    /** Whether the LLM reasons before answering; null leaves the default of the provider. */
    private final Boolean reasoning;

    /** Records the data of each run, if set. */
    protected ExperimentTracker tracker;

    /** Prompt of the last call, or null if it could not be built. */
    private String lastPrompt;

    /**
     * Creates a pipeline.
     *
     * @param metamodelFormat the format of the metamodel
     * @param modelFormat     the format of the generated model
     * @param llmProvider     the provider used to create the {@link LLMClient}
     */
    public Pipeline(RepresentationFormat metamodelFormat, RepresentationFormat modelFormat, LLMProvider llmProvider, ExperimentTracker tracker) {
        this(metamodelFormat, modelFormat, llmProvider, tracker, null);
    }

    /** @param reasoning whether the LLM reasons before answering; null leaves the default of the provider */
    public Pipeline(RepresentationFormat metamodelFormat, RepresentationFormat modelFormat, LLMProvider llmProvider, ExperimentTracker tracker, Boolean reasoning) {
        this.reasoning = reasoning;
        this.metamodelFormatter = FormatterFactory.from(metamodelFormat).create();
        this.modelExtractor = ExtractorFactory.from(modelFormat).create();
        this.formatModelValidator = FormatValidatorFactory.from(modelFormat).create();
        this.llmProvider = llmProvider;
        this.tracker = tracker;
    }

    /**
     * Generates a model of the given metamodel.
     *
     * @param metamodel the metamodel
     * @return the generated model
     * @throws RuntimeException if the LLM output is invalid
     */
    public EObject execute(EPackage metamodel, String taskRequirements, String llmModelName, Double temperature, String id, ModelValidationRule... rules) {
        lastPrompt = null;
        PreparedCall call = prepare(metamodel, taskRequirements, llmModelName, temperature, id);
        lastPrompt = call.prompt();
        return complete(metamodel, call(call), rules);
    }

    /**
     * An LLM call ready to be made: what {@link #call(PreparedCall)} needs, without using the pipeline.
     */
    public record PreparedCall(String id, String prompt, Double temperature, LLMClient client) { }

    /**
     * The outcome of an LLM call.
     *
     * @param response   the LLM response; its text and usage are null if the call failed
     * @param durationMs the time of the last attempt
     * @param attempts   the number of attempts
     * @param error      why the call failed, or null
     */
    public record CallResult(PreparedCall call, LLMResponse response, long durationMs, int attempts, RuntimeException error) { }

    /**
     * Builds the prompt and the client of a run. Uses the formatter and EMF, so it must not run at the
     * same time as other uses of EMF.
     */
    public PreparedCall prepare(EPackage metamodel, String taskRequirements, String llmModelName, Double temperature, String id) {
        LLMClient llmClient = createClient(llmModelName, temperature);

        String metamodelText = metamodelFormatter.format(MetamodelPackages.withoutTransientFeatures(metamodel));
        String prompt = PromptGenerator.buildPrompt(metamodelText, taskRequirements, metamodelFormatter.getFormat(), modelExtractor.getFormat());
        return new PreparedCall(id, prompt, temperature, llmClient);
    }

    /**
     * The prompt of a run, without creating a client: what {@link #prepare} sends to the LLM.
     */
    public static String buildPrompt(EPackage metamodel, RepresentationFormat metamodelFormat, RepresentationFormat modelFormat, String taskRequirements) {
        Formatter formatter = FormatterFactory.from(metamodelFormat).create();
        String metamodelText = formatter.format(MetamodelPackages.withoutTransientFeatures(metamodel));
        return PromptGenerator.buildPrompt(metamodelText, taskRequirements, formatter.getFormat(), modelFormat);
    }

    /**
     * Makes an LLM call, repeating it after a wait if it is rejected for the rate limit.
     * It only uses its own client, so calls can run in parallel.
     */
    public static CallResult call(PreparedCall call) {
        return call(call, RATE_LIMIT_WAITS_MS);
    }

    static CallResult call(PreparedCall call, long[] rateLimitWaitsMs) {
        for (int attempt = 1; ; attempt++) {
            long start = System.nanoTime();
            try {
                LLMResponse response = call.client().generateResponse(call.prompt());
                return new CallResult(call, response, elapsedMs(start), attempt, null);
            } catch (RuntimeException e) {
                long durationMs = elapsedMs(start);
                if (LLMClient.isRateLimit(e) && attempt <= rateLimitWaitsMs.length && waited(rateLimitWaitsMs[attempt - 1])) continue;
                return new CallResult(call, new LLMResponse(null, null, null, null), durationMs, attempt, e);
            }
        }
    }

    private static long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    /** @return false if the wait was interrupted */
    private static boolean waited(long ms) {
        try {
            Thread.sleep(ms);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * Validates the response of a call, extracts its model and records the run. Not thread-safe (EMF).
     *
     * @return the model, or null if the run failed
     */
    public EObject complete(EPackage metamodel, CallResult result, ModelValidationRule... rules) {
        return complete(metamodel, result, model -> { }, rules);
    }

    /**
     * Validates the response of a call, extracts and saves its model, and records the run.
     * Not thread-safe (EMF).
     *
     * @param saver saves the model; if it fails, the run is invalid
     * @return the model, or null if the run failed
     */
    public EObject complete(EPackage metamodel, CallResult result, Consumer<EObject> saver, ModelValidationRule... rules) {
        String id = result.call().id();
        String prompt = result.call().prompt();
        Double temperature = result.call().temperature();
        LLMClient llmClient = result.call().client();
        LLMResponse generation = result.response();
        int attempts = result.attempts();
        long durationMs = result.durationMs();

        if (result.error() != null) {
            // A failed call is a failed run
            result.error().printStackTrace();
            addFailedRun(id, prompt, generation, durationMs, attempts, result.error(), llmClient, temperature);
            return null;
        }
        String response = generation.text();

        try {
	        formatModelValidator.validate(response, metamodel);
	        EObject model = modelExtractor.extract(response, metamodel);
	        ReferenceCheck.checkReferencesInModel(model);
	        ModelConformance.checkModel(model);	// the same conformance for every format

	        ModelValidationEngine modelValidationEngine = new ModelValidationEngine();
	        modelValidationEngine.addRules(rules);
	        List<ModelValidationResult> modelValidationResults = modelValidationEngine.validate(model);
	        
	        boolean meetsSpecification = modelValidationResults.stream().allMatch(ModelValidationResult::isSuccess);

	        saver.accept(model);	// a model that cannot be saved is invalid: it goes to the catch below

	        tracker.add(new RunRecord(
	        		id, // String id,
	        		metamodelFormatter.getFormat().getDisplayName(), // String metamodelFormat,
	        		modelExtractor.getFormat().getDisplayName(), // String modelFormat,
	        		prompt, // String prompt,
	        		response, // String response,
	        		true, // boolean isFormatValid,
	        		meetsSpecification, // boolean meetsSpecification
	        		modelValidationResults, // ModelValidationResults
	        		attempts, // int attempts,
	        		durationMs, // long durationMs,
	        		null, // String errorMessage,
	        		llmClient.getClass().getName(), // String llmName,
                    temperature, // double temperature
                    generation.inputTokens(), generation.outputTokens(), generation.totalTokens()
	        		));
	        
	        return model;
        } catch (Exception e) {
        	e.printStackTrace();
        	addFailedRun(id, prompt, generation, durationMs, attempts, e, llmClient, temperature);
        	return null;
		}

    }

    /**
     * Records a run without a valid model.
     *
     * @param generation the LLM response; its text and usage are null if the call failed
     */
    private void addFailedRun(String id, String prompt, LLMResponse generation, long durationMs, int attempts, Exception error, LLMClient llmClient, Double temperature) {
    	tracker.add(new RunRecord(
        		id, // String id,
        		metamodelFormatter.getFormat().getDisplayName(), // String metamodelFormat,
        		modelExtractor.getFormat().getDisplayName(), // String modelFormat,
        		prompt, // String prompt,
        		generation.text(), // String response,
        		false, // boolean isFormatValid,
        		false, // boolean meetsSpecification
        		null, // ModelValidationResults
        		attempts, // int attempts,
        		durationMs, // long durationMs,
        		ErrorSummary.summarize(error), // String errorMessage: one sentence with the root causes
        		llmClient.getClass().getName(), // String llmName,
                temperature, // double temperature
                generation.inputTokens(), generation.outputTokens(), generation.totalTokens()
        		));
    	StringWriter stackTrace = new StringWriter();
    	error.printStackTrace(new PrintWriter(stackTrace));
    	tracker.getRuns().getLast().setErrorDetails(stackTrace.toString());
    }

    public String getLastPrompt() {
        return lastPrompt;
    }

    protected LLMClient createClient(String modelName, Double temperature) {
        return llmProvider.createClient(modelName, temperature, reasoning);
    }
}
