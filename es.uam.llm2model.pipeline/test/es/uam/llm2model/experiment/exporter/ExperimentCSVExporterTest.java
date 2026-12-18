package es.uam.llm2model.experiment.exporter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import es.uam.llm.LLMProvider;
import es.uam.llm2model.ExperimentConfig;
import es.uam.llm2model.experiment.ExperimentTracker;
import es.uam.llm2model.experiment.RunRecord;
import es.uam.llm2model.pipeline.format.RepresentationFormat;
import es.uam.llm2model.pipeline.model.validator.ModelValidationResult;

class ExperimentCSVExporterTest {

    private static ExperimentConfig config() {
        return new ExperimentConfig.Builder("MindMap", LLMProvider.OPENAI, RepresentationFormat.TOON, RepresentationFormat.TOON,
            List.of(20), List.of(19), List.of(0.0)).llmModelName("model-x").build();
    }

    private static RunRecord run(String id, String error) {
        return new RunRecord(id, "TOON", "TOON", "prompt", "response", error == null, false,
            error == null ? List.of(ModelValidationResult.forCount("InstanceCount", 20, 21)) : null,
            1, 1234, error, "client", 0.0, 10L, 20L, 30L);
    }

    @Test
    void rowHasOneValuePerColumn() {
        List<String> row = ExperimentCSVExporter.row(config(), run("r0", null));
        assertEquals(ExperimentCSVExporter.HEADER_COLUMNS.size(), row.size());
        assertEquals("r0", row.get(ExperimentCSVExporter.HEADER_COLUMNS.indexOf("id")));
        assertEquals("model-x", row.get(ExperimentCSVExporter.HEADER_COLUMNS.indexOf("llmModelName")));
        assertEquals("0.0", row.get(ExperimentCSVExporter.HEADER_COLUMNS.indexOf("temperature")));
        assertEquals("30", row.get(ExperimentCSVExporter.HEADER_COLUMNS.indexOf("totalTokens")));
        assertTrue(row.get(ExperimentCSVExporter.HEADER_COLUMNS.indexOf("validation")).contains("InstanceCount [success=false"));
    }

    @Test
    void theRunNumberGoesAfterTheIdAndComesFromIt() {
        List<String> columns = ExperimentCSVExporter.HEADER_COLUMNS;
        assertEquals(columns.indexOf("id") + 1, columns.indexOf("run"));
        assertEquals("0", ExperimentCSVExporter.row(config(), run("OPENAI-m_MindMap_TOON-TOON_is20_rsall_t0.0_r0", null)).get(columns.indexOf("run")));
        assertEquals("12", ExperimentCSVExporter.row(config(), run("OPENAI-m_r5_MindMap_TOON-TOON_is20_rs19_t0.7_r12", null)).get(columns.indexOf("run")));
        assertEquals("", ExperimentCSVExporter.row(config(), run("no-number", null)).get(columns.indexOf("run")));
    }

    @Test
    void escapesValues() {
        assertEquals("", ExperimentCSVExporter.csv(null));
        assertEquals("", ExperimentCSVExporter.csv("  "));
        assertEquals("plain", ExperimentCSVExporter.csv("plain"));
        assertEquals("\"a,b\"", ExperimentCSVExporter.csv("a,b"));
        assertEquals("\"say \"\"hi\"\"\"", ExperimentCSVExporter.csv("say \"hi\""));
        assertEquals("\"two\nlines\"", ExperimentCSVExporter.csv("two\nlines"));
    }

    @Test
    void writesTheHeaderOnceAndAppendsRuns(@TempDir Path dir) throws IOException {
        Path csv = dir.resolve("results.csv");
        ExperimentTracker tracker = new ExperimentTracker();
        tracker.add(run("r0", null));
        ExperimentCSVExporter.exportLastRun(config(), tracker, csv.toString());
        tracker.add(run("r1", "Invalid TOON: Duplicate key 'subConcepts', at line 99"));
        ExperimentCSVExporter.exportLastRun(config(), tracker, csv.toString());

        List<String> lines = Files.readAllLines(csv);
        assertEquals(3, lines.size());
        assertEquals(String.join(",", ExperimentCSVExporter.HEADER_COLUMNS), lines.get(0));
        assertTrue(lines.get(1).contains(",r0,"));
        assertTrue(lines.get(2).contains("\"Invalid TOON: Duplicate key 'subConcepts', at line 99\""));
    }

    @Test
    void upgradesLegacyHeaderKeepingABackup(@TempDir Path dir) throws IOException {
        Path csv = dir.resolve("results.csv");
        Files.writeString(csv, String.join(",", headerWithoutRun().subList(0, 14)) + "\n2026-01-01,m_is20_t0.0_r3,\"multi\nline\"\n");
        ExperimentTracker tracker = new ExperimentTracker();
        tracker.add(run("r0", null));

        ExperimentCSVExporter.exportLastRun(config(), tracker, csv.toString());

        String content = Files.readString(csv);
        assertTrue(content.startsWith(String.join(",", ExperimentCSVExporter.HEADER_COLUMNS) + "\n"));
        assertTrue(content.contains("2026-01-01,m_is20_t0.0_r3,3,\"multi\nline\",,,\n"), content);
        try (var files = Files.list(dir)) {
            assertEquals(1, files.filter(p -> p.getFileName().toString().contains(".before-upgrade-")).count());
        }
    }

    @Test
    void addsTheRunColumnToAFileWithTokensKeepingABackup(@TempDir Path dir) throws IOException {
        Path csv = dir.resolve("results.csv");
        String old = String.join(",", headerWithoutRun()) + "\n2026-01-01,m_is20_t0.0_r7,MindMap,10,20,30\n\n2026-01-01,\"m,x_r2\",MindMap,,,\n2026-01-01,no-number,MindMap,1,2,3\n";
        Files.writeString(csv, old);
        ExperimentTracker tracker = new ExperimentTracker();
        tracker.add(run("r0", null));

        ExperimentCSVExporter.exportLastRun(config(), tracker, csv.toString());

        List<String> lines = Files.readAllLines(csv);
        assertEquals(String.join(",", ExperimentCSVExporter.HEADER_COLUMNS), lines.get(0));
        assertEquals("2026-01-01,m_is20_t0.0_r7,7,MindMap,10,20,30", lines.get(1));
        assertEquals("", lines.get(2));
        assertEquals("2026-01-01,\"m,x_r2\",2,MindMap,,,", lines.get(3));
        assertEquals("2026-01-01,no-number,,MindMap,1,2,3", lines.get(4));
        assertEquals(6, lines.size());
        try (var files = Files.list(dir)) {
            Path backup = files.filter(p -> p.getFileName().toString().contains(".before-upgrade-")).findFirst().orElseThrow();
            assertEquals(old, Files.readString(backup));
        }
    }

    private static List<String> headerWithoutRun() {
        return ExperimentCSVExporter.HEADER_COLUMNS.stream().filter(c -> !c.equals("run")).toList();
    }

    @Test
    void refusesAnUnknownHeader(@TempDir Path dir) throws IOException {
        Path csv = dir.resolve("results.csv");
        Files.writeString(csv, "something,else\n");
        ExperimentTracker tracker = new ExperimentTracker();
        tracker.add(run("r0", null));
        assertThrows(IOException.class, () -> ExperimentCSVExporter.exportLastRun(config(), tracker, csv.toString()));
        assertEquals("something,else\n", Files.readString(csv));
    }
}
