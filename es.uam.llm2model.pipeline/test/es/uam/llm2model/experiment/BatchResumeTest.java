package es.uam.llm2model.experiment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import es.uam.llm.LLMProvider;
import es.uam.llm2model.Main;
import es.uam.llm2model.Main.ExperimentPlan;
import es.uam.llm2model.Main.LLMConfig;
import es.uam.llm2model.experiment.exporter.ExperimentCSVExporter;
import es.uam.llm2model.experiment.exporter.ExperimentCSVExporter.ResultsFile;
import es.uam.llm2model.pipeline.format.RepresentationFormat;

class BatchResumeTest {

    private static final String HEADER = String.join(",", ExperimentCSVExporter.HEADER_COLUMNS) + "\n";
    private static final List<String> PLAN = List.of("a_r0", "a_r1", "b_r0", "b_r1", "c_r0", "c_r1");

    @TempDir
    Path batch;

    /** The CSV line of a run, with an error message and without tokens if it is given. */
    private static String row(String id, String error) {
        List<String> values = new ArrayList<>(Collections.nCopies(ExperimentCSVExporter.HEADER_COLUMNS.size(), "1"));
        values.set(ExperimentCSVExporter.HEADER_COLUMNS.indexOf("id"), id);
        values.set(ExperimentCSVExporter.HEADER_COLUMNS.indexOf("errorMessage"), error);
        if (!error.isEmpty()) {
            values.set(ExperimentCSVExporter.HEADER_COLUMNS.indexOf("totalTokens"), "");
        }
        return String.join(",", values.stream().map(ExperimentCSVExporter::csv).toList()) + "\n";
    }

    private void writeCsv(String... rowIds) throws IOException {
        StringBuilder csv = new StringBuilder(HEADER);
        for (String id : rowIds) {
            csv.append(row(id, ""));
        }
        Files.writeString(batch.resolve(BatchResume.RESULTS_FILE), csv);
    }

    @Test
    void continuesAfterTheLastRow() throws IOException {
        writeCsv("a_r0", "a_r1", "b_r0");
        BatchResume resume = BatchResume.of(batch, PLAN, true);
        assertEquals(3, resume.rows().size());
        assertEquals(List.of(3, 4, 5), resume.pendingRuns());
        assertEquals(3, resume.remainingRuns());
        assertEquals("b_r0", resume.lastRunId());
        assertEquals("b_r1", resume.nextRunId());
        assertTrue(resume.missingRuns().isEmpty());
        assertFalse(resume.lastRowCut());
    }

    @Test
    void aBatchWithoutRowsStartsFromTheFirstRun() throws IOException {
        writeCsv();
        BatchResume resume = BatchResume.of(batch, PLAN, true);
        assertEquals(List.of(0, 1, 2, 3, 4, 5), resume.pendingRuns());
        assertNull(resume.lastRunId());
        assertEquals("a_r0", resume.nextRunId());
    }

    @Test
    void aCompleteBatchHasNothingLeft() throws IOException {
        writeCsv(PLAN.toArray(String[]::new));
        BatchResume resume = BatchResume.of(batch, PLAN, true);
        assertEquals(0, resume.remainingRuns());
        assertNull(resume.nextRunId());
    }

    @Test
    void rowsOutOfThePlanAreRefused() throws IOException {
        writeCsv("a_r0", "other_r0");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> BatchResume.of(batch, PLAN, false));
        assertTrue(e.getMessage().contains("Row 2"), e.getMessage());
    }

    /** A continued batch adds at the end the runs that had no row, so it can be continued again. */
    @Test
    void rowsInADifferentOrderAreAcceptedWithTheSavedPlan() throws IOException {
        writeCsv("b_r0", "c_r1", "a_r0");
        BatchResume resume = BatchResume.of(batch, PLAN, false);
        assertEquals(List.of(1, 3, 4), resume.pendingRuns());
        assertEquals("a_r1", resume.nextRunId());
        assertEquals("a_r0", resume.lastRunId());
    }

    @Test
    void rowsInADifferentOrderAreRefusedWithAPlanThatWasNotSaved() throws IOException {
        writeCsv("b_r0", "a_r0");
        assertThrows(IllegalArgumentException.class, () -> BatchResume.of(batch, PLAN, true));
    }

    @Test
    void moreRowsOfARunThanThePlanHasAreRefused() throws IOException {
        writeCsv("a_r0", "a_r0");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> BatchResume.of(batch, PLAN, false));
        assertTrue(e.getMessage().contains("Row 2"), e.getMessage());
    }

    @Test
    void moreRowsThanThePlanAreRefused() throws IOException {
        writeCsv("a_r0", "a_r1", "b_r0");
        assertThrows(IllegalArgumentException.class, () -> BatchResume.of(batch, List.of("a_r0", "a_r1"), false));
    }

    @Test
    void runsWithoutARowInTheMiddleAreRunWithTheSavedPlan() throws IOException {
        writeCsv("a_r0", "b_r0");
        BatchResume resume = BatchResume.of(batch, PLAN, false);
        assertEquals(List.of("a_r1"), resume.missingRuns());
        assertEquals(List.of(1, 3, 4, 5), resume.pendingRuns());
        assertEquals(4, resume.remainingRuns());
        assertEquals("a_r1", resume.nextRunId());
    }

    /** Removing rows of the CSV repeats those runs, which overwrite what they saved. */
    @Test
    void foldersOfRunsWhoseRowWasRemovedAreDeleted() throws IOException {
        writeCsv("a_r0", "b_r0");
        Path removed = Files.createDirectories(batch.resolve("a_r1"));
        Files.writeString(removed.resolve("a_r1-model.xmi"), "model");
        Path done = Files.createDirectories(batch.resolve("b_r0"));
        Files.writeString(done.resolve("b_r0-model.xmi"), "model");

        BatchResume resume = BatchResume.of(batch, PLAN, false);
        assertEquals(List.of(removed), resume.leftoverFolders());

        resume.prepare();
        assertFalse(Files.exists(removed));
        assertEquals("model", Files.readString(done.resolve("b_r0-model.xmi")));
    }

    /** A wider plan contains the rows in order, so without the exact order it would skip all these runs. */
    @Test
    void runsWithoutARowAreRefusedWithAPlanThatWasNotSaved() throws IOException {
        writeCsv("a_r0", "b_r0");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> BatchResume.of(batch, PLAN, true));
        assertTrue(e.getMessage().contains("a_r1"), e.getMessage());
    }

    @Test
    void aCutRowIsRemovedKeepingACopyAndRepeated() throws IOException {
        Path csv = batch.resolve(BatchResume.RESULTS_FILE);
        String cut = HEADER + row("a_r0", "") + "2026-11-05T14:51:51,a_r1,1,\"quoted and cu";
        Files.writeString(csv, cut);

        BatchResume resume = BatchResume.of(batch, PLAN, true);
        assertTrue(resume.lastRowCut());
        assertEquals(1, resume.rows().size());
        assertEquals("a_r1", resume.nextRunId());

        resume.prepare();
        assertEquals(HEADER + row("a_r0", ""), Files.readString(csv));
        try (Stream<Path> files = Files.list(batch)) {
            List<Path> backups = files.filter(f -> f.getFileName().toString().contains("before-resume")).toList();
            assertEquals(1, backups.size());
            assertEquals(cut, Files.readString(backups.get(0)));
        }
    }

    @Test
    void aRowCutOnAFullLineWithFewerValuesIsRemoved() throws IOException {
        Files.writeString(batch.resolve(BatchResume.RESULTS_FILE), HEADER + row("a_r0", "") + "2026,a_r1\n");
        BatchResume resume = BatchResume.of(batch, PLAN, true);
        assertTrue(resume.lastRowCut());
        assertEquals("a_r1", resume.nextRunId());
    }

    @Test
    void aWrongRowInTheMiddleIsRefused() throws IOException {
        Files.writeString(batch.resolve(BatchResume.RESULTS_FILE), HEADER + "2026,a_r0\n" + row("a_r1", ""));
        assertThrows(IOException.class, () -> BatchResume.of(batch, PLAN, true));
    }

    @Test
    void anUnknownHeaderIsRefused() throws IOException {
        Files.writeString(batch.resolve(BatchResume.RESULTS_FILE), "timestamp,id\n");
        assertThrows(IOException.class, () -> BatchResume.of(batch, PLAN, true));
    }

    @Test
    void valuesWithCommasQuotesAndNewlinesAreRead() throws IOException {
        String error = "first, \"second\"\nthird";
        Files.writeString(batch.resolve(BatchResume.RESULTS_FILE), HEADER + row("a_r0", error));
        ResultsFile results = ExperimentCSVExporter.readResults(batch.resolve(BatchResume.RESULTS_FILE));
        assertFalse(results.lastRowCut());
        assertEquals(1, results.rows().size());
        assertEquals(error, results.rows().get(0).get(ExperimentCSVExporter.HEADER_COLUMNS.indexOf("errorMessage")));
    }

    @Test
    void rowsReadAreEscapedAgainAsTheyWere() throws IOException {
        String line = row("a_r0", "first, \"second\"\nthird");
        Files.writeString(batch.resolve(BatchResume.RESULTS_FILE), HEADER + line);
        List<String> values = ExperimentCSVExporter.readResults(batch.resolve(BatchResume.RESULTS_FILE)).rows().get(0);
        assertEquals(line, String.join(",", values.stream().map(ExperimentCSVExporter::csv).toList()) + "\n");
    }

    @Test
    void foldersOfRunsWithoutARowAreDeleted() throws IOException {
        writeCsv("a_r0");
        Path done = Files.createDirectories(batch.resolve("a_r0"));
        Path leftover = Files.createDirectories(batch.resolve("a_r1"));
        Files.writeString(leftover.resolve("a_r1-prompt.txt"), "prompt");

        BatchResume resume = BatchResume.of(batch, PLAN, true);
        assertEquals(List.of(leftover), resume.leftoverFolders());

        resume.prepare();
        assertTrue(Files.exists(done));
        assertFalse(Files.exists(leftover));
    }

    /** With instances 10, 10, the IDs repeat and the second folder of each run has the suffix _2. */
    @Test
    void repeatedRunIdsAreFollowedInOrder() throws IOException {
        List<String> plan = List.of("a_r0", "a_r1", "a_r0", "a_r1");
        writeCsv("a_r0", "a_r1", "a_r0");
        Path first = Files.createDirectories(batch.resolve("a_r0"));
        Path second = Files.createDirectories(batch.resolve("a_r0_2"));
        Path done = Files.createDirectories(batch.resolve("a_r1"));
        Path leftover = Files.createDirectories(batch.resolve("a_r1_2"));

        BatchResume resume = BatchResume.of(batch, plan, true);
        assertEquals(List.of(3), resume.pendingRuns());
        assertEquals("a_r1", resume.nextRunId());
        assertEquals(first, resume.runDirectory(0));
        assertEquals(done, resume.runDirectory(1));
        assertEquals(second, resume.runDirectory(2));
        assertEquals(List.of(leftover), resume.leftoverFolders());
    }

    @Test
    void theFailedCallsAtTheEndAreCounted() throws IOException {
        Files.writeString(batch.resolve(BatchResume.RESULTS_FILE),
                HEADER + row("a_r0", "timeout") + row("a_r1", "") + row("b_r0", "timeout") + row("b_r1", "timeout"));
        assertEquals(2, BatchResume.of(batch, PLAN, true).lastFailedCalls());
    }

    @Test
    void theLatestBatchIsTheNewestWithAResultsFile(@TempDir Path root) throws IOException {
        assertEquals(Optional.empty(), BatchResume.latestBatch(root.resolve("missing")));
        assertEquals(Optional.empty(), BatchResume.latestBatch(root));

        Path older = Files.createDirectories(root.resolve("2026-11-05_13-23-51"));
        Files.writeString(older.resolve(BatchResume.RESULTS_FILE), HEADER);
        Path sameSecond = Files.createDirectories(root.resolve("2026-11-05_13-23-51_2"));
        Files.writeString(sameSecond.resolve(BatchResume.RESULTS_FILE), HEADER);
        Files.createDirectories(root.resolve("2026-11-05_13-23-59"));	// no results.csv
        Path notBatch = Files.createDirectories(root.resolve("stats"));
        Files.writeString(notBatch.resolve(BatchResume.RESULTS_FILE), HEADER);

        assertEquals(Optional.of(sameSecond), BatchResume.latestBatch(root));
    }

    @Test
    void theRunIdsOfAPlanFollowItsOrderAndCount() {
        ExperimentPlan plan = new ExperimentPlan(
                List.of(new LLMConfig(LLMProvider.DEEPSEEK, "m1", false, null), new LLMConfig(LLMProvider.OPENAI, "m/2", true, null)),
                List.of("MindMap", "UML"),
                List.of(Map.entry(RepresentationFormat.XML, RepresentationFormat.XML)),
                List.of(10, 50),
                List.of(0.0, 0.7),
                2, 60, null,
                false, false, false, false, false, false, false, false, false, false);

        List<String> ids = Main.runIds(plan);
        assertEquals(Main.countRuns(plan), ids.size());
        assertEquals("DEEPSEEK-m1_MindMap_XML-XML_is10_rsall_t0.0_r0", ids.get(0));
        assertEquals("DEEPSEEK-m1_MindMap_XML-XML_is10_rsall_t0.0_r1", ids.get(1));
        assertEquals("DEEPSEEK-m1_MindMap_XML-XML_is50_rsall_t0.0_r0", ids.get(2));
        assertEquals("DEEPSEEK-m1_UML_XML-XML_is10_rsall_t0.0_r0", ids.get(4));
        assertEquals("OPENAI-m/2_MindMap_XML-XML_is10_rsall_t0.0_r0", ids.get(8));
        assertEquals("OPENAI-m/2_MindMap_XML-XML_is10_rsall_t0.7_r0", ids.get(12));
    }

    /** The same model with and without reasoning must not share IDs, folders or groups in the charts. */
    @Test
    void theRunIdsTellApartTheReasoningOfAModel() {
        ExperimentPlan plan = new ExperimentPlan(
                List.of(new LLMConfig(LLMProvider.DEEPSEEK, "m1", false, true), new LLMConfig(LLMProvider.DEEPSEEK, "m1", false, false)),
                List.of("MindMap"),
                List.of(Map.entry(RepresentationFormat.XML, RepresentationFormat.XML)),
                List.of(10),
                List.of(0.0),
                1, 60, null,
                false, false, false, false, false, false, false, false, false, false);

        assertEquals(List.of("DEEPSEEK-m1-reasoning_MindMap_XML-XML_is10_rsall_t0.0_r0", "DEEPSEEK-m1_MindMap_XML-XML_is10_rsall_t0.0_r0"),
                Main.runIds(plan));
    }
}
