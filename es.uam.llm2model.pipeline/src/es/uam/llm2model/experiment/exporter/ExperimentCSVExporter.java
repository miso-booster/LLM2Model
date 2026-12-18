package es.uam.llm2model.experiment.exporter;

import java.io.File;
import java.io.FileWriter;
import java.io.FileReader;
import java.io.IOException;
import java.io.PushbackReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import es.uam.llm2model.ExperimentConfig;
import es.uam.llm2model.experiment.ExperimentTracker;
import es.uam.llm2model.experiment.RunRecord;
import es.uam.llm2model.pipeline.model.validator.ModelValidationResult;

public class ExperimentCSVExporter {

	private static final String ID_COLUMNS = "timestamp," + "id,";
	private static final String RESULT_COLUMNS = "metamodelName," + "llmProvider," + "llmModelName," +
			"metamodelFormat," + "modelFormat," +
			"formatValid," + "meetsSpecification," +
			"attempts," + "durationMs," +
			"temperature," + "errorMessage," + "validation";
	private static final String TOKEN_COLUMNS = ",inputTokens,outputTokens,totalTokens";

	private static final String LEGACY_HEADER = ID_COLUMNS + RESULT_COLUMNS;
	private static final String HEADER_WITHOUT_RUN = LEGACY_HEADER + TOKEN_COLUMNS;
	private static final String HEADER = ID_COLUMNS + "run," + RESULT_COLUMNS + TOKEN_COLUMNS;

	/** CSV column names, in the order of {@link #row(ExperimentConfig, RunRecord)}. */
	public static final List<String> HEADER_COLUMNS = List.of(HEADER.split(","));

	/** The run number at the end of an experiment ID (e.g., "..._t0.0_r3"). */
	private static final Pattern RUN_IN_ID = Pattern.compile("_r(\\d+)\"?$");


	/**
	 * Exports last experiment result to CSV.
	 */
	public static void export(ExperimentConfig config, ExperimentTracker tracker, String path) throws IOException {

		try (FileWriter writer = openWriter(path)) {

			List<RunRecord> runs = tracker.getRuns();
			
			for (RunRecord r : runs) {
				generateLine(config, writer, r);
			}
		}
	}

	private static List<String> generateLine(ExperimentConfig config, FileWriter writer, RunRecord r) throws IOException {
		List<String> row = row(config, r);
		writer.write(String.join(",", row.stream().map(ExperimentCSVExporter::csv).toList()));
		writer.write("\n");
		return row;
	}

	/**
	 * Returns the unescaped CSV values of a run, in the order of {@link #HEADER_COLUMNS}.
	 */
	public static List<String> row(ExperimentConfig config, RunRecord r) {
		String validationResultsText = "";
		if (r.getValidationResults() != null) {
			for (ModelValidationResult vr : r.getValidationResults()) {
				validationResultsText += vr.getRuleName() + " [success=" + vr.isSuccess() + " - " + vr.getMessage() + " ] ";
			}
		}

		return Arrays.asList(
				java.time.LocalDateTime.now().toString(),
				r.getId(),
				runNumber(r.getId()),
				config.getMetamodelName(),
				config.getLlmProvider().name(),
				config.getLLMModelLabel(),
				r.getMetamodelFormat(),
				r.getModelFormat(),
				String.valueOf(r.isFormatValid()),
				String.valueOf(r.isMeetsSpecification()),
				String.valueOf(r.getAttempts()),
				String.valueOf(r.getDurationMs()),
				String.valueOf(r.getTemperature()),
				r.getErrorMessage(),
				validationResultsText,
				tokenValue(r.getInputTokens()),
				tokenValue(r.getOutputTokens()),
				tokenValue(r.getTotalTokens()));
	}
	
	/**
	 * Exports last experiment result to CSV.
	 *
	 * @return the values written, in the order of {@link #HEADER_COLUMNS}
	 */
	public static List<String> exportLastRun(ExperimentConfig config, ExperimentTracker tracker, String path) throws IOException {

		try (FileWriter writer = openWriter(path)) {

			RunRecord r = tracker.getRuns().getLast();
			return generateLine(config, writer, r);
		}
	}

	private static String tokenValue(Long value) {
		return value == null ? "" : value.toString();
	}

	/** Returns the number of run of an experiment id, or an empty value if it has none. */
	private static String runNumber(String id) {
		Matcher run = RUN_IN_ID.matcher(id == null ? "" : id);
		return run.find() ? run.group(1) : "";
	}

	private static FileWriter openWriter(String filename) throws IOException {
		File file = new File(filename);
		if (!file.exists() || file.length() == 0) {
			try (FileWriter writer = new FileWriter(file)) {
				writer.write(HEADER + "\n");
			}
		} else {
			String header;
			try (PushbackReader reader = new PushbackReader(new FileReader(file))) {
				header = readRecord(reader);
			}
			if (LEGACY_HEADER.equals(header) || HEADER_WITHOUT_RUN.equals(header)) {
				upgradeCsv(file.toPath().toAbsolutePath(), LEGACY_HEADER.equals(header));
			} else if (!HEADER.equals(header)) {
				throw new IOException("Unrecognized results CSV header; file left unchanged: " + filename);
			}
		}
		return new FileWriter(file, true);
	}

	/** Adds the run column and missing usage columns to rows of older CSV files, keeping a backup. */
	private static void upgradeCsv(Path path, boolean addTokens) throws IOException {
		Path upgraded = Files.createTempFile(path.getParent(), "results-upgrade-", ".tmp");
		try {
			try (PushbackReader reader = new PushbackReader(new FileReader(path.toFile()));
			     FileWriter writer = new FileWriter(upgraded.toFile())) {
				readRecord(reader); // header without the run column
				writer.write(HEADER + "\n");
				String record;
				while ((record = readRecord(reader)) != null) {
					writer.write(record.isEmpty() ? "\n" : withRun(record) + (addTokens ? ",,," : "") + "\n");
				}
			}
			Path backup = Files.createTempFile(path.getParent(), path.getFileName() + ".before-upgrade-", ".csv");
			Files.copy(path, backup, StandardCopyOption.REPLACE_EXISTING);
			try {
				Files.move(upgraded, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(upgraded, path, StandardCopyOption.REPLACE_EXISTING);
			}
			System.out.println("Added columns to " + path + "; original CSV saved to " + backup);
		} finally {
			Files.deleteIfExists(upgraded);
		}
	}

	/** Inserts the run value after the id, the second field of a CSV record without the run column. */
	private static String withRun(String record) {
		boolean quoted = false;
		int idStart = -1;
		for (int i = 0; i < record.length(); i++) {
			char c = record.charAt(i);
			if (c == '"') quoted = !quoted;
			if (c == ',' && !quoted) {
				if (idStart >= 0) return record.substring(0, i) + "," + runNumber(record.substring(idStart, i)) + record.substring(i);
				idStart = i + 1;
			}
		}
		return record + "," + (idStart >= 0 ? runNumber(record.substring(idStart)) : "");
	}

	/**
	 * The contents of a results CSV.
	 *
	 * @param rows       the complete rows, with unescaped values in the order of {@link #HEADER_COLUMNS}
	 * @param lastRowCut whether the file ends with an incomplete row
	 * @param validText  the text of the file without the incomplete row
	 */
	public record ResultsFile(List<List<String>> rows, boolean lastRowCut, String validText) { }

	/**
	 * Reads a results CSV, which may end with an incomplete row.
	 *
	 * @throws IOException if it cannot be read or is not valid
	 */
	public static ResultsFile readResults(Path path) throws IOException {
		// Lenient decoding: a row cut in the middle of a character is discarded below
		String text = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
		List<List<String>> records = new ArrayList<>();
		List<Integer> recordEnds = new ArrayList<>();
		List<String> fields = new ArrayList<>();
		StringBuilder field = new StringBuilder();
		boolean quoted = false;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (quoted) {
				if (c != '"') {
					field.append(c);
				} else if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
					field.append('"');
					i++;
				} else {
					quoted = false;
				}
			} else if (c == '"' && field.length() == 0) {
				quoted = true;
			} else if (c == ',') {
				fields.add(field.toString());
				field.setLength(0);
			} else if (c == '\n') {
				fields.add(field.toString());
				field.setLength(0);
				records.add(List.copyOf(fields));
				fields.clear();
				recordEnds.add(i + 1);
			} else if (c != '\r' || i + 1 == text.length() || text.charAt(i + 1) != '\n') {
				field.append(c);
			}
		}

		if (records.isEmpty()) return new ResultsFile(List.of(), !text.isEmpty(), "");
		if (!records.get(0).equals(HEADER_COLUMNS)) throw new IOException("Unrecognized results CSV header: " + path);

		List<List<String>> rows = new ArrayList<>(records.subList(1, records.size()));
		int validEnd = recordEnds.getLast();
		boolean lastRowCut = validEnd < text.length();
		if (!rows.isEmpty() && rows.getLast().size() != HEADER_COLUMNS.size()) {
			rows.removeLast();
			validEnd = recordEnds.get(recordEnds.size() - 2);
			lastRowCut = true;
		}
		for (int i = 0; i < rows.size(); i++) {
			if (rows.get(i).size() != HEADER_COLUMNS.size()) {
				throw new IOException("Row " + (i + 1) + " of " + path + " does not have " + HEADER_COLUMNS.size() + " values");
			}
		}
		return new ResultsFile(List.copyOf(rows), lastRowCut, text.substring(0, validEnd));
	}

	/**
	 * Removes the incomplete last row of a results CSV, retaining an exact backup.
	 */
	public static void removeCutRow(Path path, ResultsFile results) throws IOException {
		Path absolute = path.toAbsolutePath();
		Path repaired = Files.createTempFile(absolute.getParent(), "results-repair-", ".tmp");
		try {
			Files.writeString(repaired, results.validText());
			Path backup = Files.createTempFile(absolute.getParent(), absolute.getFileName() + ".before-resume-", ".csv");
			Files.copy(absolute, backup, StandardCopyOption.REPLACE_EXISTING);
			try {
				Files.move(repaired, absolute, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(repaired, absolute, StandardCopyOption.REPLACE_EXISTING);
			}
			System.out.println("Removed an incomplete row from " + absolute + "; original CSV saved to " + backup);
		} finally {
			Files.deleteIfExists(repaired);
		}
	}

	/** Reads a logical CSV record, preserving quoted newlines and escaped quotes. */
	private static String readRecord(PushbackReader reader) throws IOException {
		StringBuilder record = new StringBuilder();
		boolean quoted = false;
		int next;
		while ((next = reader.read()) != -1) {
			char c = (char) next;
			if (c == '"') quoted = !quoted;
			if (!quoted && (c == '\n' || c == '\r')) {
				if (c == '\r') {
					int following = reader.read();
					if (following != -1 && following != '\n') reader.unread(following);
				}
				return record.toString();
			}
			record.append(c);
		}
		if (quoted) throw new IOException("Unterminated quoted CSV field; cannot upgrade results");
		return record.length() == 0 ? null : record.toString();
	}

	/**
	 * CSV safe escaping.
	 */
	public static String csv(String value) {

		if (value == null || value.isBlank()) {
			return "";
		}

		String escaped = value.replace("\"", "\"\"");

		if (escaped.contains(",") || escaped.contains("\n") || escaped.contains("\r") || escaped.contains("\"")) {
			return "\"" + escaped + "\"";
		}

		return escaped;
	}
}
