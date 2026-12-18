package es.uam.llm2model.experiment;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import es.uam.llm2model.ExperimentConfig;
import es.uam.llm2model.experiment.exporter.ExperimentCSVExporter;
import es.uam.llm2model.experiment.task.GenericInstancesTask;

/** Prints the progress of a batch to the console and forwards every notification to another listener. */
public class ConsoleProgress implements RunListener {

	private static final int BAR_WIDTH = 30;

	private final RunListener delegate;
	private final List<String> metamodelNames;
	private final int total;
	private final boolean printResult;
	private final boolean oneByOne;
	private final PrintStream out;
	private int done;

	/**
	 * @param metamodelNames the metamodels of the batch, in execution order
	 * @param total          the number of runs of the batch
	 * @param printResult    whether to print the result of each run
	 */
	public ConsoleProgress(RunListener delegate, List<String> metamodelNames, int total, boolean printResult, PrintStream out) {
		this(delegate, metamodelNames, total, 0, printResult, out);
	}

	/** @param alreadyDone the runs of the batch already done */
	public ConsoleProgress(RunListener delegate, List<String> metamodelNames, int total, int alreadyDone, boolean printResult, PrintStream out) {
		this(delegate, metamodelNames, total, alreadyDone, printResult, true, out);
	}

	/** @param oneByOne whether the runs are executed one at a time */
	public ConsoleProgress(RunListener delegate, List<String> metamodelNames, int total, int alreadyDone, boolean printResult, boolean oneByOne, PrintStream out) {
		this.delegate = delegate;
		this.metamodelNames = metamodelNames;
		this.total = total;
		this.done = alreadyDone;
		this.printResult = printResult;
		this.oneByOne = oneByOne;
		this.out = out;
	}

	public int getDone() {
		return done;
	}

	@Override
	public void onBatchStarted(Path outputDirectory) {
		delegate.onBatchStarted(outputDirectory);
	}

	@Override
	public void onRunStarted(ExperimentConfig config, String runId, int instances, int references,
			double temperature, int runIndex) {
		out.println(describe(config, instances, references, temperature, runIndex));
		delegate.onRunStarted(config, runId, instances, references, temperature, runIndex);
	}

	@Override
	public void onRunCompleted(ExperimentConfig config, RunRecord record, List<String> csvRow) {
		delegate.onRunCompleted(config, record, csvRow);
		if (printResult) out.println(result(csvRow));
		finished();
	}

	@Override
	public void onRunFailed(ExperimentConfig config, String runId, Exception error) {
		delegate.onRunFailed(config, runId, error);
		if (printResult) out.println("\t\tRun failed: " + runId + ": " + error.getMessage());
		finished();
	}

	@Override
	public boolean isCancelling() {
		return delegate.isCancelling();
	}

	private void finished() {
		done++;
		out.println(progress(done, total));
	}

	/** The line describing a run. */
	String describe(ExperimentConfig config, int instances, int references, double temperature, int runIndex) {
		String metamodel = config.getMetamodelName();
		int position = metamodelNames.indexOf(metamodel);
		List<String> previous = position < 0 ? List.of() : metamodelNames.subList(0, position);
		return "\t\tLLM: " + config.getLlmProvider() + " " + config.getLLMModelLabel()
				+ " | Metamodel " + (position + 1) + "/" + metamodelNames.size() + ": " + metamodel
				+ (oneByOne ? " (done: " + (previous.isEmpty() ? "none" : String.join(", ", previous)) + ")" : "")
				+ " | Formats: " + config.getMetamodelFormat().getDisplayName() + " -> " + config.getModelFormat().getDisplayName()
				+ " | Instances: " + instances
				+ " | References: " + (references == GenericInstancesTask.ANY_REFERENCES ? "as many as possible" : String.valueOf(references))
				+ " | Temperature: " + temperature + " | Run " + (runIndex + 1) + "/" + config.getNumRuns();
	}

	/**
	 * The result of a run: its values, its error, if any, and a line per validation rule.
	 *
	 * @param csvRow the values of the run, in the order of {@code ExperimentCSVExporter.HEADER_COLUMNS}
	 */
	static String result(List<String> csvRow) {
		List<String> values = new ArrayList<>();
		List<String> details = new ArrayList<>();
		for (int i = 0; i < csvRow.size(); i++) {
			String column = ExperimentCSVExporter.HEADER_COLUMNS.get(i);
			String value = csvRow.get(i) == null ? "" : csvRow.get(i);
			switch (column) {
				case "formatValid", "meetsSpecification" -> values.add(column + ": " + ("true".equals(value) ? "yes" : "no"));
				case "errorMessage" -> { if (!value.isBlank()) details.add("\t\terrorMessage: " + value); }
				case "validation" -> {
					for (String part : value.split(" \\] ?")) {
						if (part.isBlank()) continue;
						details.add("\t\t" + (part.contains("success=true") ? "[OK] " : "[FAIL] ")
								+ part.replaceFirst("\\[success=(true|false) - ", "").trim());
					}
				}
				default -> values.add(column + ": " + value);
			}
		}
		details.add(0, "\t\t" + String.join(" | ", values));
		return String.join(System.lineSeparator(), details);
	}

	/** "done/total [=== (p%)   ]". */
	static String progress(int done, int total) {
		int percent = total == 0 ? 100 : (int) Math.round(100.0 * done / total);
		int filled = total == 0 ? BAR_WIDTH : (int) Math.round((double) BAR_WIDTH * done / total);
		String label = " (" + percent + "%)";
		String bar = "=".repeat(filled) + label + " ".repeat(BAR_WIDTH - filled);
		return done + "/" + total + " [" + bar + "]";
	}
}
