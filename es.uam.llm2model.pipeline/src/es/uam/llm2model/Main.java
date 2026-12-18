package es.uam.llm2model;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import org.eclipse.emf.ecore.EPackage;

import es.uam.llm.LLMProvider;
import es.uam.llm2model.experiment.BatchResume;
import es.uam.llm2model.experiment.ConsoleProgress;
import es.uam.llm2model.experiment.FeasibilityCheck;
import es.uam.llm2model.experiment.ParallelCalls;
import es.uam.llm2model.experiment.RunListener;
import es.uam.llm2model.persistence.MetamodelPersistence;
import es.uam.llm2model.pipeline.format.RepresentationFormat;

public class Main {

	/**
	 * @param reasoning whether the LLM reasons before answering; null leaves the default of the provider
	 */
	public record LLMConfig(LLMProvider provider, String modelName, boolean temperatureAllowed, Boolean reasoning) {

		/** The model as the results show it. */
		public String label() {
			return ExperimentConfig.modelLabel(modelName, reasoning);
		}
	}

	/**
	 * All the parameters of a batch of experiments. The values used by {@link #main(String[])}
	 * (and offered by default in the web interface) are defined in {@link #paperPlan()}.
	 */
	public record ExperimentPlan(
			List<LLMConfig> llms,
			List<String> metamodelNames,
			List<Map.Entry<RepresentationFormat, RepresentationFormat>> formats,
			List<Integer> instances,
			List<Double> temperatures,
			int numRuns,
			int timeoutSeconds,
			Set<Parallelism> parallelism,	// loops whose LLM calls run in parallel; empty or null: none
			boolean printPrompt, boolean printResponse, boolean printModel,
			boolean printRunId,	// prints the run ID before each run
			boolean printResult,	// prints the result of each run
			boolean saveMetamodel, boolean saveModel,
			boolean saveResponse,	// saves the LLM response to a txt file
			boolean savePrompt,	// saves the prompt to a txt file
			boolean debug) {

		public ExperimentPlan {
			parallelism = parallelism == null ? Set.of() : Set.copyOf(parallelism);
		}

		/** The same plan with other parallel calls. */
		public ExperimentPlan withParallelism(Set<Parallelism> value) {
			return new ExperimentPlan(llms, metamodelNames, formats, instances, temperatures, numRuns, timeoutSeconds, value,
					printPrompt, printResponse, printModel, printRunId, printResult,
					saveMetamodel, saveModel, saveResponse, savePrompt, debug);
		}
	}

	public static void main(String[] args) throws IOException {
		run(paperPlan(), new RunListener() { });
	}

	/** The experiment of the paper: 5 LLM configurations, 10 format combinations, 6 metamodels, 3 sizes and 10 runs. */
	public static ExperimentPlan paperPlan() {
		List<LLMConfig> llms = List.of(
				new LLMConfig(LLMProvider.CLAUDE, "claude-sonnet-5-5", false, true),
				new LLMConfig(LLMProvider.GEMINI, "gemini-3.8-flash", false, true),
				new LLMConfig(LLMProvider.DEEPSEEK, "deepseek-v4-flash", false, true),
				new LLMConfig(LLMProvider.DEEPSEEK, "deepseek-v4-flash", false, false),
				new LLMConfig(LLMProvider.OPENAI, "gpt-5.4", false, false)
			);

		// Metamodels in resources/metamodels folder
		List<String> metamodelNames = List.of("MindMap", "Wizards", "apromore", "ecore", "cpntools", "UML");

		// JSON is the pivot: the input format varies with JSON output, and the output format with JSON input
		List<Map.Entry<RepresentationFormat, RepresentationFormat>> formats =
				List.of(
						Map.entry(RepresentationFormat.FLEXMI, RepresentationFormat.JSON),
						Map.entry(RepresentationFormat.RDF, RepresentationFormat.JSON),
						Map.entry(RepresentationFormat.TOON, RepresentationFormat.JSON),
						Map.entry(RepresentationFormat.XML, RepresentationFormat.JSON),
						Map.entry(RepresentationFormat.JSON, RepresentationFormat.JSON),
						Map.entry(RepresentationFormat.JSON, RepresentationFormat.FLEXMI),
						Map.entry(RepresentationFormat.JSON, RepresentationFormat.RDF),
						Map.entry(RepresentationFormat.JSON, RepresentationFormat.TOON),
						Map.entry(RepresentationFormat.JSON, RepresentationFormat.XML),
						Map.entry(RepresentationFormat.JSON, RepresentationFormat.JAVA)
				);

		List<Integer> instances = List.of(10, 50, 100);
		List<Double> temperatures = List.of(0.0);
		int numRuns = 10;
		int timeoutSeconds = 360;	// LLM timeout in seconds
		Set<Parallelism> parallelism = Set.of();	// loops whose LLM calls run in parallel

		boolean printPrompt = false;
		boolean printResponse = false;
		boolean printModel = false;
		boolean printRunId = false;
		boolean printResult = true;
		boolean saveMetamodel = true;
		boolean saveModel = true;
		boolean saveResponse = true;
		boolean savePrompt = true;
		boolean debug = false;

		return new ExperimentPlan(llms, metamodelNames, formats, instances, temperatures,
				numRuns, timeoutSeconds, parallelism,
				printPrompt, printResponse, printModel, printRunId, printResult,
				saveMetamodel, saveModel, saveResponse, savePrompt, debug);
	}

	/**
	 * Runs every experiment of the plan, writing its outputs into a new
	 * outputs/yyyy-MM-dd_HH-mm-ss/ folder.
	 *
	 * @return the folder with this batch's results.csv, metamodels, models and responses
	 */
	public static Path run(ExperimentPlan plan, RunListener listener) throws IOException {
		return run(plan, listener, Path.of("outputs"));
	}

	/**
	 * Runs every experiment of the plan (used by {@link #main(String[])} and the web interface).
	 * All outputs of the batch are written into a new folder of {@code outputsRoot} named after
	 * the start date and time (yyyy-MM-dd_HH-mm-ss), so folders sort chronologically by name.
	 * Stops between runs when the current thread is interrupted.
	 *
	 * @return the folder with this batch's results.csv, metamodels, models and responses
	 */
	public static Path run(ExperimentPlan plan, RunListener listener, Path outputsRoot) throws IOException {
		return runBatch(plan, listener, createBatchDirectory(outputsRoot), IntStream.range(0, countRuns(plan)).boxed().toList());
	}

	/**
	 * Continues an interrupted batch of this plan, running the runs without a row in its results.csv,
	 * wherever they are in the plan, and writing into the same folder and CSV.
	 *
	 * @param resume the comparison of the CSV with this plan, from {@link #runIds(ExperimentPlan)}
	 * @return the folder of the batch
	 */
	public static Path resume(ExperimentPlan plan, RunListener listener, BatchResume resume) throws IOException {
		resume.prepare();
		return runBatch(plan, listener, resume.batchDirectory(), resume.pendingRuns());
	}

	/** The IDs of the runs of a plan, in the order they are executed. */
	public static List<String> runIds(ExperimentPlan plan) {
		List<String> ids = new ArrayList<>();
		for (LLMConfig llm : plan.llms()) {
			for (String metamodelName : plan.metamodelNames()) {
				for (Map.Entry<RepresentationFormat, RepresentationFormat> format : plan.formats()) {
					ids.addAll(ExperimentLauncher.runIds(config(plan, llm, metamodelName, format, "")));
				}
			}
		}
		return ids;
	}

	/** A run of a plan, with the values of the loops it belongs to. */
	public record PlanRun(LLMConfig llm, String metamodelName, RepresentationFormat metamodelFormat, RepresentationFormat modelFormat, int instances) { }

	/** The runs of a plan, in the order of {@link #runIds(ExperimentPlan)}. */
	public static List<PlanRun> runs(ExperimentPlan plan) {
		List<PlanRun> runs = new ArrayList<>();
		for (LLMConfig llm : plan.llms()) {
			for (String metamodelName : plan.metamodelNames()) {
				for (Map.Entry<RepresentationFormat, RepresentationFormat> format : plan.formats()) {
					for (ExperimentLauncher.PlannedRun run : ExperimentLauncher.plannedRuns(config(plan, llm, metamodelName, format, ""))) {
						runs.add(new PlanRun(llm, metamodelName, format.getKey(), format.getValue(), run.instance()));
					}
				}
			}
		}
		return runs;
	}

	private static ExperimentConfig config(ExperimentPlan plan, LLMConfig llm, String metamodelName,
			Map.Entry<RepresentationFormat, RepresentationFormat> format, String outputsFolder) {
		return new ExperimentConfig.Builder(
				metamodelName, llm.provider(),
				format.getKey(), // metamodel format
				format.getValue(), // model format
				plan.instances(), List.of(), llm.temperatureAllowed ? plan.temperatures() : List.of(0.0)
			)
			.numRuns(plan.numRuns())
			.basePath("").outputsFolder(outputsFolder)
			.metamodelsFolder("metamodels/")
			.printPrompt(plan.printPrompt()).printResponse(plan.printResponse()).printModel(plan.printModel())
			.printRunId(plan.printRunId())
			.saveMetamodel(plan.saveMetamodel()).saveModel(plan.saveModel())
			.saveResponse(plan.saveResponse())
			.savePrompt(plan.savePrompt())
			.debug(plan.debug())
			.llmModelName(llm.modelName())
			.reasoning(llm.reasoning())
			.build();
	}

	/**
	 * @param runsToExecute the positions of the runs to execute, in the order of {@link #runIds(ExperimentPlan)}
	 */
	private static Path runBatch(ExperimentPlan plan, RunListener listener, Path batchDirectory, List<Integer> runsToExecute) throws IOException {
		LLMProvider.withTimeout(plan.timeoutSeconds());
		String outputsFolder = batchDirectory.toString().replace('\\', '/') + "/";
		System.out.println("Writing outputs to " + batchDirectory.toAbsolutePath());
		FeasibilityReport feasibility = feasibilityReport(plan);
		for (String warning : feasibility.warnings()) {
			System.out.println("WARNING: " + warning);
		}
		int totalRuns = countRuns(plan);
		int alreadyDone = totalRuns - runsToExecute.size();
		System.out.println("Runs to execute: " + runsToExecute.size() + (alreadyDone > 0 ? " (continuing: " + alreadyDone + " of " + totalRuns + " already done)" : ""));
		listener = new ConsoleProgress(listener, plan.metamodelNames(), totalRuns, alreadyDone, plan.printResult(), plan.parallelism().isEmpty(), System.out);
		listener.onBatchStarted(batchDirectory);

		Map<Object, List<ParallelCalls.Run>> lines = new LinkedHashMap<>();
		int firstRun = 0;
		for (LLMConfig llm : plan.llms()) {
			for (String metamodelName : plan.metamodelNames()) {
				for (Map.Entry<RepresentationFormat, RepresentationFormat> format : plan.formats()) {
					ExperimentConfig config = config(plan, llm, metamodelName, format, outputsFolder);
					List<ExperimentLauncher.PlannedRun> plannedRuns = ExperimentLauncher.plannedRuns(config);
					int first = firstRun;
					int end = first + plannedRuns.size();
					List<Integer> configRuns = runsToExecute.stream().filter(run -> run >= first && run < end).map(run -> run - first).toList();
					firstRun = end;
					if (configRuns.isEmpty()) continue;

					ConfigurationRuns configuration = new ConfigurationRuns(config, listener, configRuns.size());
					for (int position : configRuns) {
						ExperimentLauncher.PlannedRun planned = plannedRuns.get(position);
						Object line = Parallelism.line(plan.parallelism(), llm, metamodelName, format, planned.temperature(), planned.instance(), planned.runIndex());
						lines.computeIfAbsent(line, key -> new ArrayList<>()).add(new PlannedRun(configuration, position));
					}
				}
			}
		}
		if (lines.size() > 1) System.out.println("LLM calls at the same time: up to " + lines.size() + " (" + plan.parallelism() + ")");
		ParallelCalls.execute(List.copyOf(lines.values()));
		return batchDirectory;
	}

	/**
	 * The launcher of a configuration, created for its first run and released after its last one.
	 */
	private static final class ConfigurationRuns {
		private final ExperimentConfig config;
		private final RunListener listener;
		private int runsLeft;
		private ExperimentLauncher launcher;

		ConfigurationRuns(ExperimentConfig config, RunListener listener, int runs) {
			this.config = config;
			this.listener = listener;
			this.runsLeft = runs;
		}

		ExperimentLauncher launcher() {
			if (launcher == null) launcher = new ExperimentLauncher(config, listener);
			return launcher;
		}

		void runFinished() {
			if (--runsLeft > 0) return;
			try {
				launcher.finished();
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
			launcher = null;
		}
	}

	private static final class PlannedRun implements ParallelCalls.Run {
		private final ConfigurationRuns configuration;
		private final int position;
		private ExperimentLauncher.PendingRun pending;

		PlannedRun(ConfigurationRuns configuration, int position) {
			this.configuration = configuration;
			this.position = position;
		}

		@Override
		public boolean prepare() {
			pending = configuration.launcher().startRun(position);
			if (pending == null) configuration.runFinished();
			return pending != null;
		}

		@Override
		public void call() {
			pending.call();
		}

		@Override
		public void complete() {
			configuration.launcher().finishRun(pending);
			pending = null;
			configuration.runFinished();
		}
	}

	/** The number of runs of a plan. An LLM without temperature only runs with 0.0. */
	public static int countRuns(ExperimentPlan plan) {
		int perTemperature = plan.instances().size() * plan.numRuns()
				* plan.metamodelNames().size() * plan.formats().size();
		int total = 0;
		for (LLMConfig llm : plan.llms()) {
			total += perTemperature * (llm.temperatureAllowed() ? plan.temperatures().size() : 1);
		}
		return total;
	}

	/**
	 * The numbers of instances that no model of the plan's metamodels can have (see {@link FeasibilityCheck}).
	 */
	public record FeasibilityReport(List<String> warnings) { }

	/**
	 * The feasibility report of a plan. Metamodels that cannot be loaded are skipped.
	 */
	public static FeasibilityReport feasibilityReport(ExperimentPlan plan) {
		List<String> warnings = new ArrayList<>();
		List<Integer> instances = plan.instances().stream().distinct().toList();
		for (String metamodelName : plan.metamodelNames()) {
			EPackage metamodel = loadMetamodel(metamodelName);
			if (metamodel == null) continue;
			for (FeasibilityCheck.Result result : FeasibilityCheck.ranges(metamodel, instances)) {
				if (!result.instancesFeasible()) warnings.add(metamodelName + ": " + result.rangeMessage());
			}
		}
		return new FeasibilityReport(warnings);
	}

	/** The metamodel metamodels/{name}.ecore of the classpath, or null if it cannot be loaded. */
	public static EPackage loadMetamodel(String metamodelName) {
		try {
			return MetamodelPersistence.loadEcore("metamodels/" + metamodelName + ".ecore");
		} catch (RuntimeException e) {
			return null;
		}
	}

	/** Creates outputsRoot/yyyy-MM-dd_HH-mm-ss (with a numeric suffix if it already exists). */
	private static Path createBatchDirectory(Path outputsRoot) throws IOException {
		String name = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
		Path directory = outputsRoot.resolve(name);
		for (int i = 2; Files.exists(directory); i++) {
			directory = outputsRoot.resolve(name + "_" + i);
		}
		Files.createDirectories(directory);
		return directory;
	}
}
