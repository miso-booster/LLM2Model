package es.uam.llm2model.experiment;

import java.nio.file.Path;
import java.util.List;

import es.uam.llm2model.ExperimentConfig;

/** Receives progress notifications while experiments run. */
public interface RunListener {

    /** Called once per batch with the folder where all its outputs are written. */
    default void onBatchStarted(Path outputDirectory) {
    }

    /** Called before a single run starts. */
    default void onRunStarted(ExperimentConfig config, String runId) {
    }

    /** Called before a single run starts, with the parameters of the run (runIndex from 0). */
    default void onRunStarted(ExperimentConfig config, String runId, int instances, int references,
            double temperature, int runIndex) {
        onRunStarted(config, runId);
    }

    /**
     * Called after a run has been exported to the results CSV.
     *
     * @param csvRow the values written to the CSV, in the order of {@code ExperimentCSVExporter.HEADER_COLUMNS}
     */
    default void onRunCompleted(ExperimentConfig config, RunRecord record, List<String> csvRow) {
    }

    /** Called when a run, or the setup of an experiment, fails with an exception. */
    default void onRunFailed(ExperimentConfig config, String runId, Exception error) {
    }

    /** Whether the batch is being cancelled. */
    default boolean isCancelling() {
        return false;
    }
}
