package es.uam.llm2model;

import java.io.IOException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;

import es.uam.llm2model.experiment.ExperimentTracker;
import es.uam.llm2model.experiment.RunListener;
import es.uam.llm2model.experiment.RunRecord;
import es.uam.llm2model.experiment.exporter.ExperimentCSVExporter;
import es.uam.llm2model.experiment.task.GenericInstancesTask;
import es.uam.llm2model.persistence.MetamodelPersistence;
import es.uam.llm2model.persistence.ModelPersistence;
import es.uam.llm2model.pipeline.MetamodelPackages;
import es.uam.llm2model.pipeline.Pipeline;
import es.uam.llm2model.pipeline.model.validator.ModelValidationRule;
import es.uam.llm2model.pipeline.model.validator.rules.InstanceCountRule;
import es.uam.llm2model.pipeline.model.validator.rules.ReferenceCountRule;
import es.uam.llm2model.pipeline.model.validator.rules.ClassDistributionRule;
import es.uam.llm2model.pipeline.model.validator.rules.ModelStructureRule;
import es.uam.llm2model.pipeline.model.validator.rules.OptionalAttributeCoverageRule;
import es.uam.llm2model.pipeline.model.validator.rules.ReferenceCoverageRule;
import es.uam.llm2model.util.EMFModelPrinter;

/**
 * Executes a batch of LLM-to-model generation experiments.
 */
public class ExperimentLauncher {

	private final ExperimentConfig config;
	private final ExperimentTracker tracker;
	private final Pipeline pipeline;
	private final EPackage metamodel;
	private final RunListener listener;
	private final List<PlannedRun> runs;

	/**
	 * @param listener notified of each run's progress and of the exported CSV row
	 */
	public ExperimentLauncher(ExperimentConfig config, RunListener listener) {
		this.config = config;
		this.listener = listener;
		this.tracker = new ExperimentTracker();
		this.pipeline = new Pipeline(config.getMetamodelFormat(), config.getModelFormat(), config.getLlmProvider(), tracker, config.getReasoning());
		this.metamodel = loadMetamodel();
		this.runs = plannedRuns(config);
		if (config.isSaveMetamodel()) saveMetamodelCopy();
	}

	/** A run of a configuration, with runIndex from 0. */
	public record PlannedRun(String id, double temperature, int instance, int reference, int runIndex) { }

	/**
	 * A run between {@link ExperimentLauncher#startRun(int)} and {@link ExperimentLauncher#finishRun(PendingRun)}.
	 */
	public static final class PendingRun {
		private final PlannedRun run;
		private final ModelValidationRule[] rules;
		private final Pipeline.PreparedCall preparedCall;
		private Pipeline.CallResult result;

		private PendingRun(PlannedRun run, ModelValidationRule[] rules, Pipeline.PreparedCall preparedCall) {
			this.run = run;
			this.rules = rules;
			this.preparedCall = preparedCall;
		}

		/** Makes the LLM call of the run: the only step that can run in another thread. */
		public void call() {
			result = Pipeline.call(preparedCall);
		}
	}

	/**
	 * Starts a run and prepares its LLM call.
	 *
	 * @param position the position of the run in the order of {@link #runIds(ExperimentConfig)}
	 * @return null if the run failed before the call
	 */
	public PendingRun startRun(int position) {
		PlannedRun run = runs.get(position);
		listener.onRunStarted(config, run.id(), run.instance(), run.reference(), run.temperature(), run.runIndex());
		try {
			if (config.isPrintRunId()) System.out.println("Running ID: " + run.id());
			registerMetamodel();

			boolean anyReferences = run.reference() == GenericInstancesTask.ANY_REFERENCES;
			String taskRequirements = (anyReferences ? new GenericInstancesTask(run.instance()) : new GenericInstancesTask(run.instance(), run.reference())).build();
			return new PendingRun(run, validationRules(run), pipeline.prepare(metamodel, taskRequirements, config.getLLMModelName(), run.temperature(), run.id()));
		} catch (Exception e) {
			e.printStackTrace();
			listener.onRunFailed(config, run.id(), e);
			return null;
		}
	}

	/**
	 * Validates the response of a run, saves its outputs and adds its row to the CSV.
	 */
	public void finishRun(PendingRun pending) {
		try {
			finishExperiment(pending);
			List<String> csvRow = ExperimentCSVExporter.exportLastRun(config, tracker, config.getBasePath() + config.getOutputsFolder() + "results.csv");
			listener.onRunCompleted(config, tracker.getRuns().getLast(), csvRow);
		} catch (Exception e) {
			e.printStackTrace();
			listener.onRunFailed(config, pending.run.id(), e);
		}
	}

	/** Called after the last run of this configuration. */
	public void finished() throws IOException {
		if (config.isDebug()) showResults();
	}

	/**
	 * The runs of a configuration, in the order they are executed.
	 */
	public static List<PlannedRun> plannedRuns(ExperimentConfig config) {
		// Without numbers of references, each number of instances asks for as many as possible
		boolean anyReferences = config.getReferences().isEmpty();
		int minSize = anyReferences ? config.getInstances().size() : Math.min(config.getInstances().size(), config.getReferences().size());

		List<PlannedRun> runs = new ArrayList<>();
		for (double temperature : config.getTemperatures()) {
			for (int experimentIndex = 0; experimentIndex < minSize; experimentIndex++) {
				int instance = config.getInstances().get(experimentIndex);
				int reference = anyReferences ? GenericInstancesTask.ANY_REFERENCES : config.getReferences().get(experimentIndex);

				for (int runIndex = 0; runIndex < config.getNumRuns(); runIndex++) {
					runs.add(new PlannedRun(buildExperimentId(config, temperature, instance, reference, runIndex), temperature, instance, reference, runIndex));
				}
			}
		}
		return runs;
	}

	/**
	 * The IDs of the runs of a configuration, in the order they are executed.
	 */
	public static List<String> runIds(ExperimentConfig config) {
		return plannedRuns(config).stream().map(PlannedRun::id).toList();
	}

	/** The folder name of a run: its ID without the characters that a folder name cannot have. */
	public static String runFolderName(String id) {
		return id.replaceAll("[<>:\"/\\\\|?*]", "_");
	}

	/** The folder of a run inside the batch folder, named after the run ID. A repeated ID gets a numeric suffix. */
	private Path runDirectory(String id) {
		String name = runFolderName(id);
		Path batchDirectory = Path.of(config.getBasePath(), config.getOutputsFolder());
		Path directory = batchDirectory.resolve(name);
		for (int i = 2; Files.exists(directory); i++) {
			directory = batchDirectory.resolve(name + "_" + i);
		}
		return directory;
	}

	/**
	 * A file in the folder of a run, named after the folder: {folder}-{suffix}.
	 */
	private Path runFile(Path runDirectory, String suffix) {
		return runDirectory.resolve(runDirectory.getFileName() + "-" + suffix);
	}

	/**
	 * Saves a text file in the folder of a run.
	 */
	private void saveText(Path runDirectory, String suffix, String text) throws IOException {
		Files.createDirectories(runDirectory);
		Files.writeString(runFile(runDirectory, suffix), text);
	}

	private static ModelValidationRule[] validationRules(PlannedRun run) {
		InstanceCountRule instanceRule = new InstanceCountRule(run.instance());
		return run.reference() == GenericInstancesTask.ANY_REFERENCES
				? new ModelValidationRule[] { instanceRule, new ReferenceCountRule(), new ReferenceCoverageRule(),
						new ClassDistributionRule(), new OptionalAttributeCoverageRule(), new ModelStructureRule() }
				: new ModelValidationRule[] { instanceRule, new ReferenceCountRule(run.reference()),
						new ClassDistributionRule(), new OptionalAttributeCoverageRule(), new ModelStructureRule() };
	}

	/** Registers the metamodel of this configuration, since another configuration may have registered its own copy. */
	private void registerMetamodel() {
		MetamodelPackages.register(EPackage.Registry.INSTANCE, metamodel);
	}

	/**
	 * Processes the response of a run.
	 */
	private void finishExperiment(PendingRun pending) throws IOException {
		String id = pending.run.id();
		String prompt = pending.preparedCall.prompt();
		registerMetamodel();
		Path runDirectory = runDirectory(id);
		EObject model;
		// Inside the pipeline, so a model that cannot be saved is an invalid run
		Consumer<EObject> saver = config.isSaveModel()
				? m -> ModelPersistence.saveXMI(m, runFile(runDirectory, "model" + config.getModelExtension()).toString())
				: m -> { };
		try {
			model = pipeline.complete(metamodel, pending.result, saver, pending.rules);
		} finally {
			// also when the LLM call fails, as the prompt helps to diagnose it
			if (config.isSavePrompt()) saveText(runDirectory, "prompt.txt", prompt);
		}

		RunRecord record = tracker.getRuns().getLast();
		// Without a response, the call may have been interrupted by the cancellation: this is not a result
		if (record.getResponse() == null && listener.isCancelling()) throw new CancellationException(record.getErrorMessage());

		if (config.isSaveResponse() && record.getResponse() != null) saveText(runDirectory, "response.txt", record.getResponse());
		if (record.getErrorDetails() != null) saveText(runDirectory, "error.txt", record.getErrorDetails());

		if (config.isPrintPrompt()) System.out.println(tracker.getRuns().getLast().getPrompt());
		if (config.isPrintResponse()) System.out.println(tracker.getRuns().getLast().getResponse());
		if (config.isPrintModel()) EMFModelPrinter.printModel(model);
	}

	/**
	 * Builds a unique experiment identifier.
	 */
	private static String buildExperimentId(ExperimentConfig config, double temperature, int instance, int reference, int runIndex) {
		return config.getLlmProvider().toString() + "-" + config.getLLMModelLabel() + "_" + config.getMetamodelName() + "_" + config.getMetamodelFormat().getDisplayName() + "-"
				+ config.getModelFormat().getDisplayName() + "_is" + instance
				+ "_rs" + (reference == GenericInstancesTask.ANY_REFERENCES ? "all" : String.valueOf(reference)) + "_t" + temperature
				+ "_r" + runIndex;
	}

	/**
	 * Loads the metamodel from disk.
	 */
	private EPackage loadMetamodel() {
		return MetamodelPersistence.loadEcore(config.getBasePath() + config.getMetamodelsFolder() + config.getMetamodelName() + config.getMetamodelExtension());
	}

	/**
	 * Saves a copy of the metamodel into outputs.
	 */
	private void saveMetamodelCopy() {
		MetamodelPersistence.saveEcore(metamodel, config.getBasePath() + config.getOutputsFolder()
		+ config.getMetamodelsFolder() + config.getMetamodelName() + config.getMetamodelExtension());
	}

	/**
	 * Prints and exports experiment results.
	 */
	private void showResults() throws IOException {
		tracker.printSummary();
		tracker.printRunRecords();
	}
}
