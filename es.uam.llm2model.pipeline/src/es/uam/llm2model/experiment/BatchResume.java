package es.uam.llm2model.experiment;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import es.uam.llm2model.ExperimentLauncher;
import es.uam.llm2model.experiment.exporter.ExperimentCSVExporter;
import es.uam.llm2model.experiment.exporter.ExperimentCSVExporter.ResultsFile;

/** Continues an interrupted batch: the runs of the plan without a row in its results.csv are the ones left. */
public final class BatchResume {

	public static final String RESULTS_FILE = "results.csv";

	private static final Pattern BATCH_FOLDER = Pattern.compile("\\d{4}-\\d{2}-\\d{2}_\\d{2}-\\d{2}-\\d{2}(_\\d+)?");
	private static final int ID_COLUMN = ExperimentCSVExporter.HEADER_COLUMNS.indexOf("id");
	private static final int ERROR_COLUMN = ExperimentCSVExporter.HEADER_COLUMNS.indexOf("errorMessage");
	private static final int TOKENS_COLUMN = ExperimentCSVExporter.HEADER_COLUMNS.indexOf("totalTokens");

	private final Path batchDirectory;
	private final ResultsFile results;
	private final List<String> rowIds;
	private final List<String> planIds;
	private final List<Integer> pendingRuns;
	private final List<String> missingRuns;
	private final List<Path> leftoverFolders;

	private BatchResume(Path batchDirectory, ResultsFile results, List<String> planIds, List<Integer> pendingRuns, List<String> missingRuns) {
		this.batchDirectory = batchDirectory;
		this.results = results;
		this.rowIds = results.rows().stream().map(row -> row.get(ID_COLUMN)).toList();
		this.planIds = planIds;
		this.pendingRuns = pendingRuns;
		this.missingRuns = missingRuns;
		this.leftoverFolders = findLeftoverFolders();
	}

	/**
	 * The most recent batch folder of outputsRoot (yyyy-MM-dd_HH-mm-ss, with an optional numeric
	 * suffix) that has a results.csv.
	 */
	public static Optional<Path> latestBatch(Path outputsRoot) throws IOException {
		if (!Files.isDirectory(outputsRoot)) return Optional.empty();
		try (Stream<Path> folders = Files.list(outputsRoot)) {
			return folders
					.filter(folder -> BATCH_FOLDER.matcher(folder.getFileName().toString()).matches())
					.filter(folder -> Files.isRegularFile(folder.resolve(RESULTS_FILE)))
					.max(Comparator.comparing(folder -> folder.getFileName().toString()));
		}
	}

	/**
	 * Compares the results.csv of a batch with its plan.
	 *
	 * @param planIds    the IDs of the runs of the plan, in execution order
	 * @param exactOrder whether the rows must be exactly the first runs of the plan
	 * @throws IOException              if the CSV cannot be read
	 * @throws IllegalArgumentException if the rows do not follow the plan
	 */
	public static BatchResume of(Path batchDirectory, List<String> planIds, boolean exactOrder) throws IOException {
		ResultsFile results = ExperimentCSVExporter.readResults(batchDirectory.resolve(RESULTS_FILE));
		List<String> rowIds = results.rows().stream().map(row -> row.get(ID_COLUMN)).toList();
		checkRows(rowIds, planIds, exactOrder);

		// A repeated ID matches the first runs of the plan with that ID
		Map<String, Integer> rowsLeft = new HashMap<>();
		rowIds.forEach(id -> rowsLeft.merge(id, 1, Integer::sum));
		List<Integer> pending = new ArrayList<>();
		int lastDone = -1;
		for (int run = 0; run < planIds.size(); run++) {
			if (rowsLeft.merge(planIds.get(run), -1, Integer::sum) >= 0) {
				lastDone = run;
			} else {
				pending.add(run);
			}
		}
		int lastDoneRun = lastDone;
		List<String> missing = pending.stream().filter(run -> run < lastDoneRun).map(planIds::get).toList();
		return new BatchResume(batchDirectory, results, List.copyOf(planIds), List.copyOf(pending), missing);
	}

	/**
	 * @throws IllegalArgumentException if the rows are not runs of the plan or, with exactOrder, are
	 *                                  not exactly its first runs
	 */
	private static void checkRows(List<String> rowIds, List<String> planIds, boolean exactOrder) {
		Map<String, Integer> runsLeft = new HashMap<>();
		planIds.forEach(id -> runsLeft.merge(id, 1, Integer::sum));
		for (int row = 0; row < rowIds.size(); row++) {
			String id = rowIds.get(row);
			String problem = null;
			if (exactOrder && !(row < planIds.size() && planIds.get(row).equals(id))) {
				problem = "the plan " + (row < planIds.size() ? "has " + planIds.get(row) + " there" : "has only " + planIds.size() + " runs");
			} else if (runsLeft.merge(id, -1, Integer::sum) < 0) {
				problem = "the plan has no run left with that ID";
			}
			if (problem != null) {
				throw new IllegalArgumentException("Row " + (row + 1) + " of " + RESULTS_FILE + " is " + id + ", but " + problem
						+ ". This is not the plan of that batch");
			}
		}
	}

	public Path batchDirectory() {
		return batchDirectory;
	}

	/** The complete rows of the CSV, with unescaped values. */
	public List<List<String>> rows() {
		return results.rows();
	}

	public String lastRunId() {
		return rowIds.isEmpty() ? null : rowIds.getLast();
	}

	public String nextRunId() {
		return remainingRuns() == 0 ? null : planIds.get(pendingRuns.getFirst());
	}

	public int totalRuns() {
		return planIds.size();
	}

	/** The positions in the plan of the runs without a row, the ones to run, in the order of the plan. */
	public List<Integer> pendingRuns() {
		return pendingRuns;
	}

	public int remainingRuns() {
		return pendingRuns.size();
	}

	/** The runs without a row that come before a run with a row. */
	public List<String> missingRuns() {
		return missingRuns;
	}

	/** Whether the CSV ends with an incomplete row, that {@link #prepare()} removes. */
	public boolean lastRowCut() {
		return results.lastRowCut();
	}

	/** The number of LLM calls that failed (no tokens) at the end of the CSV, which count as done. */
	public int lastFailedCalls() {
		List<List<String>> rows = results.rows();
		int failed = 0;
		while (failed < rows.size() && isFailedCall(rows.get(rows.size() - 1 - failed))) {
			failed++;
		}
		return failed;
	}

	private static boolean isFailedCall(List<String> row) {
		return !row.get(ERROR_COLUMN).isBlank() && row.get(TOKENS_COLUMN).isBlank();
	}

	/** The folders of runs that have to be run and have no row, that {@link #prepare()} deletes. */
	public List<Path> leftoverFolders() {
		return leftoverFolders;
	}

	/** The folder of a row of the CSV (a run ID repeated in the batch gets a numeric suffix). */
	public Path runDirectory(int rowIndex) {
		String id = rowIds.get(rowIndex);
		return folder(id, Collections.frequency(rowIds.subList(0, rowIndex + 1), id));
	}

	private Path folder(String id, int occurrence) {
		String name = ExperimentLauncher.runFolderName(id);
		return batchDirectory.resolve(occurrence == 1 ? name : name + "_" + occurrence);
	}

	private List<Path> findLeftoverFolders() {
		Map<String, Integer> rowsOfRun = new HashMap<>();
		for (String id : rowIds) {
			rowsOfRun.merge(id, 1, Integer::sum);
		}
		List<Path> folders = new ArrayList<>();
		for (String id : pendingRuns.stream().map(planIds::get).distinct().toList()) {
			int occurrence = rowsOfRun.getOrDefault(id, 0) + 1;
			for (Path folder = folder(id, occurrence); Files.exists(folder); folder = folder(id, ++occurrence)) {
				folders.add(folder);
			}
		}
		return List.copyOf(folders);
	}

	/**
	 * Prepares the batch to append rows: removes the incomplete last row of the CSV, keeping a backup,
	 * and deletes the folders of the runs that are going to be run.
	 */
	public void prepare() throws IOException {
		if (lastRowCut()) ExperimentCSVExporter.removeCutRow(batchDirectory.resolve(RESULTS_FILE), results);
		for (Path folder : leftoverFolders) {
			deleteFolder(folder);
		}
	}

	private static void deleteFolder(Path folder) throws IOException {
		List<Path> paths;
		try (Stream<Path> walk = Files.walk(folder)) {
			paths = walk.sorted(Comparator.reverseOrder()).toList();
		}
		for (Path path : paths) {
			Files.delete(path);
		}
	}
}
