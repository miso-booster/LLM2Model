package es.uam.llm2model.web;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.function.ToIntFunction;
import java.util.stream.IntStream;

import es.uam.llm2model.ExperimentConfig;
import es.uam.llm2model.Main;
import es.uam.llm2model.Main.ExperimentPlan;
import es.uam.llm2model.experiment.BatchResume;
import es.uam.llm2model.experiment.RunListener;
import es.uam.llm2model.experiment.RunRecord;
import es.uam.llm2model.experiment.exporter.ExperimentCSVExporter;
import es.uam.llm2model.pipeline.format.RepresentationFormat;

/**
 * Runs a plan with {@link Main#run(ExperimentPlan, RunListener)} in a background thread, collecting
 * the rows written to the results CSV.
 */
public class ExperimentJob implements RunListener {

    public enum State { RUNNING, CANCELLING, FINISHED, CANCELLED, FAILED }

    /** A CSV row with the prompt and response of its run and, if it failed, the error summary and the stack trace. */
    public record Row(List<String> values, String prompt, String response, String error, String exception) { }

    public record Failure(String runId, String message) { }

    /**
     * A loop of the plan, for the progress shown in the web.
     *
     * @param items   the values of the loop, in execution order
     * @param current the position of the last run started, or -1
     * @param active  the positions of the runs in progress
     */
    public record Loop(String label, List<String> items, int current, List<Integer> active) { }

    /** A run in progress: with parallel LLM calls, there may be several. */
    private record RunInProgress(String runId, long startNanos, ExperimentConfig config, int instances, double temperature, int runIndex) { }

    /** The file of a batch folder with its plan, used to continue the batch. */
    public static final String PLAN_FILE = "plan.json";

    private final ExperimentPlan plan;
    private final Path outputsRoot;
    private final BatchResume resume;
    private final String planJson;
    private final int previousRows;
    private final int totalRuns;
    private final String startedAt = LocalDateTime.now().toString();
    private final long startNanos = System.nanoTime();
    private final long previousElapsedMs;
    private final List<Row> rows = new ArrayList<>();
    private final List<Failure> failures = new ArrayList<>();
    private final Thread thread;

    private State state = State.RUNNING;
    private String finishedAt;
    private Path outputDirectory;
    private final List<RunInProgress> runsInProgress = new ArrayList<>();
    private ExperimentConfig currentConfig;
    private int currentInstances;
    private double currentTemperature;
    private int currentRunIndex;
    private int startedRuns;
    private String error;
    private Long finishedElapsedMs;

    /**
     * @param outputsRoot the folder where the batch folder is created
     * @param planJson    the plan saved in the batch folder
     */
    public ExperimentJob(ExperimentPlan plan, Path outputsRoot, String planJson) {
        this(plan, outputsRoot, null, planJson);
    }

    /**
     * Continues an interrupted batch.
     *
     * @param resume   the comparison of the batch's results.csv with the plan
     * @param planJson the plan to save in the batch folder, if it has none
     */
    public ExperimentJob(ExperimentPlan plan, BatchResume resume, String planJson) {
        this(plan, null, resume, planJson);
    }

    private ExperimentJob(ExperimentPlan plan, Path outputsRoot, BatchResume resume, String planJson) {
        this.plan = plan;
        this.outputsRoot = outputsRoot;
        this.resume = resume;
        this.planJson = planJson;
        this.previousRows = resume == null ? 0 : resume.rows().size();
        this.startedRuns = previousRows;
        if (resume != null) {
            int error = ExperimentCSVExporter.HEADER_COLUMNS.indexOf("errorMessage");
            for (List<String> values : resume.rows()) {
                rows.add(new Row(values, null, null, values.get(error).isBlank() ? null : values.get(error), null));
            }
        }
        this.previousElapsedMs = resume == null ? 0 : durationOf(resume.rows());
        this.totalRuns = countRuns(plan);
        this.thread = new Thread(this::execute, "experiment-job");
        this.thread.setDaemon(true);
    }

    public void start() {
        thread.start();
    }

    /** The time spent on the rows of previous executions. */
    private static long durationOf(List<List<String>> rows) {
        int duration = ExperimentCSVExporter.HEADER_COLUMNS.indexOf("durationMs");
        long total = 0;
        for (List<String> values : rows) {
            try {
                total += Long.parseLong(values.get(duration));
            } catch (NumberFormatException e) {
                // a row without a duration adds nothing to this approximation
            }
        }
        return total;
    }

    /** The time spent on the whole batch, including previous executions. */
    private long elapsedMs() {
        return previousElapsedMs + (System.nanoTime() - startNanos) / 1_000_000;
    }

    public synchronized void cancel() {
        if (state == State.RUNNING) {
            state = State.CANCELLING;
            thread.interrupt();
        }
    }

    public synchronized boolean isActive() {
        return state == State.RUNNING || state == State.CANCELLING;
    }

    private void execute() {
        State end;
        try {
            if (resume != null) {
                Main.resume(plan, this, resume);
            } else {
                Main.run(plan, this, outputsRoot);
            }
            end = Thread.currentThread().isInterrupted() ? State.CANCELLED : State.FINISHED;
        } catch (CancellationException e) {
            end = State.CANCELLED;
        } catch (Exception e) {
            e.printStackTrace();
            synchronized (this) {
                error = describe(e);
            }
            end = Thread.currentThread().isInterrupted() ? State.CANCELLED : State.FAILED;
        }
        synchronized (this) {
            state = (state == State.CANCELLING) ? State.CANCELLED : end;
            runsInProgress.clear();
            finishedAt = LocalDateTime.now().toString();
            finishedElapsedMs = elapsedMs();
        }
    }

    // ==========================
    // RunListener
    // ==========================

    @Override
    public synchronized void onBatchStarted(Path outputDirectory) {
        this.outputDirectory = outputDirectory;
        Path planFile = outputDirectory.resolve(PLAN_FILE);
        try {
            // Before any LLM call: a batch that could not be continued fails here
            if (!Files.exists(planFile)) Files.writeString(planFile, planJson);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public synchronized void onRunStarted(ExperimentConfig config, String runId, int instances, int references,
            double temperature, int runIndex) {
        // The interrupt flag may have been cleared by the LLM client during a call,
        // so stop here too: this exception is thrown outside the launcher's per-run catch.
        if (state == State.CANCELLING) throw new CancellationException("Cancelled before " + runId);
        runsInProgress.add(new RunInProgress(runId, System.nanoTime(), config, instances, temperature, runIndex));
        currentConfig = config;
        currentInstances = instances;
        currentTemperature = temperature;
        currentRunIndex = runIndex;
        startedRuns++;
    }

    @Override
    public synchronized void onRunCompleted(ExperimentConfig config, RunRecord record, List<String> csvRow) {
        rows.add(new Row(csvRow, record.getPrompt(), record.getResponse(), record.getErrorMessage(), record.getErrorDetails()));
        runEnded(record.getId());
    }

    @Override
    public synchronized void onRunFailed(ExperimentConfig config, String runId, Exception error) {
        failures.add(new Failure(runId, describe(error)));
        runEnded(runId);
    }

    /** A run ID may be repeated in a plan: only one of its runs has ended. */
    private void runEnded(String runId) {
        for (int i = 0; i < runsInProgress.size(); i++) {
            if (runsInProgress.get(i).runId().equals(runId)) {
                runsInProgress.remove(i);
                return;
            }
        }
    }

    @Override
    public synchronized boolean isCancelling() {
        return state == State.CANCELLING;
    }

    // ==========================
    // Views for the web API
    // ==========================

    public synchronized Map<String, Object> status(int sinceRow) {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("state", state);
        status.put("startedAt", startedAt);
        status.put("finishedAt", finishedAt);
        status.put("totalRuns", totalRuns);
        status.put("startedRuns", startedRuns);
        status.put("continuedFromRow", previousRows);
        status.put("completedRuns", rows.size());
        status.put("failedRuns", failures.size());
        // The run in progress that started first, with its elapsed time measured on the server clock
        RunInProgress oldest = runsInProgress.isEmpty() ? null : runsInProgress.getFirst();
        status.put("currentRunId", oldest == null ? null : oldest.runId());
        status.put("currentRunElapsedMs", oldest == null ? null : (System.nanoTime() - oldest.startNanos()) / 1_000_000);
        status.put("runsInProgress", runsInProgress.size());
        status.put("totalElapsedMs", finishedElapsedMs != null ? finishedElapsedMs : elapsedMs());
        status.put("outputDirectory", outputDirectory == null ? null : outputDirectory.toAbsolutePath().toString());
        status.put("error", error);
        status.put("rowOffset", Math.min(sinceRow, rows.size()));
        status.put("rows", rows.subList(Math.min(sinceRow, rows.size()), rows.size()).stream().map(Row::values).toList());
        status.put("failures", List.copyOf(failures));
        status.put("loops", loops());
        return status;
    }

    /**
     * The loops of the plan, from the outermost to the innermost. The temperature is left out when
     * there is only one.
     */
    private List<Loop> loops() {
        ExperimentConfig config = currentConfig;
        List<Double> temperatures = config == null ? plan.temperatures() : config.getTemperatures();

        List<Loop> loops = new ArrayList<>();
        List<String> llms = plan.llms().stream().map(llm -> llm.provider() + "-" + llm.label()).toList();
        ToIntFunction<ExperimentConfig> llm = c -> llms.indexOf(c.getLlmProvider() + "-" + c.getLLMModelLabel());
        ToIntFunction<ExperimentConfig> metamodel = c -> plan.metamodelNames().indexOf(c.getMetamodelName());
        ToIntFunction<ExperimentConfig> format = c -> plan.formats().indexOf(Map.entry(c.getMetamodelFormat(), c.getModelFormat()));
        loops.add(new Loop("LLM", llms, config == null ? -1 : llm.applyAsInt(config), active(run -> llm.applyAsInt(run.config()))));
        loops.add(new Loop("Metamodel", plan.metamodelNames(), config == null ? -1 : metamodel.applyAsInt(config), active(run -> metamodel.applyAsInt(run.config()))));
        loops.add(new Loop("Format", plan.formats().stream().map(ExperimentJob::formatName).toList(),
                config == null ? -1 : format.applyAsInt(config), active(run -> format.applyAsInt(run.config()))));
        if (temperatures.size() > 1) {
            loops.add(new Loop("Temperature", temperatures.stream().map(String::valueOf).toList(), config == null ? -1 : temperatures.indexOf(currentTemperature),
                    active(run -> temperatures.indexOf(run.temperature()))));
        }
        loops.add(new Loop("Instances", plan.instances().stream().map(String::valueOf).toList(), config == null ? -1 : plan.instances().indexOf(currentInstances),
                active(run -> plan.instances().indexOf(run.instances()))));
        loops.add(new Loop("Run", IntStream.range(0, plan.numRuns()).mapToObj(run -> "r" + run).toList(), config == null ? -1 : currentRunIndex,
                active(RunInProgress::runIndex)));
        return loops;
    }

    private List<Integer> active(ToIntFunction<RunInProgress> position) {
        return runsInProgress.stream().map(position::applyAsInt).distinct().sorted().toList();
    }

    private static String formatName(Map.Entry<RepresentationFormat, RepresentationFormat> format) {
        return format.getKey().getDisplayName() + " → " + format.getValue().getDisplayName();
    }

    public synchronized Row row(int index) {
        if (index < 0 || index >= rows.size()) return null;
        Row row = rows.get(index);
        return index < previousRows ? withSavedTexts(row, resume.runDirectory(index)) : row;
    }

    /** A row of the execution being continued, with the texts saved in the folder of its run. */
    private static Row withSavedTexts(Row row, Path runDirectory) {
        return new Row(row.values(), savedText(runDirectory, "prompt.txt"), savedText(runDirectory, "response.txt"),
                row.error(), savedText(runDirectory, "error.txt"));
    }

    /** A file of the folder of a run, or null if it was not saved. */
    private static String savedText(Path runDirectory, String suffix) {
        try {
            return Files.readString(runDirectory.resolve(runDirectory.getFileName() + "-" + suffix));
        } catch (IOException e) {
            return null;
        }
    }

    /** Name (start date and time) of this batch's output folder, once created. */
    public synchronized String outputDirectoryName() {
        return outputDirectory == null ? null : outputDirectory.getFileName().toString();
    }

    public synchronized List<List<String>> csvRows() {
        return rows.stream().map(Row::values).toList();
    }

    /** Number of runs Main.run performs for a plan (same loops as Main and ExperimentLauncher). */
    public static int countRuns(ExperimentPlan plan) {
        return Main.countRuns(plan);
    }

    private static String describe(Throwable e) {
        StringBuilder sb = new StringBuilder(e.getClass().getSimpleName() + ": " + e.getMessage());
        for (Throwable c = e.getCause(); c != null && c != c.getCause(); c = c.getCause()) {
            sb.append(" / caused by ").append(c.getClass().getSimpleName()).append(": ").append(c.getMessage());
        }
        return sb.toString();
    }
}
