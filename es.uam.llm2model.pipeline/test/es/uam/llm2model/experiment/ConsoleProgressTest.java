package es.uam.llm2model.experiment;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

import es.uam.llm2model.experiment.exporter.ExperimentCSVExporter;

class ConsoleProgressTest {

	@Test
	void barShowsDoneTotalAndPercentage() {
		assertEquals("0/10 [ (0%)                              ]", ConsoleProgress.progress(0, 10));
		assertEquals("5/10 [=============== (50%)               ]", ConsoleProgress.progress(5, 10));
		assertEquals("10/10 [============================== (100%)]", ConsoleProgress.progress(10, 10));
	}

	@Test
	void resultShowsTheColumnsOfTheResultsTable() {
		List<String> row = List.of("2026-11-03T22:10:39", "run-id", "0", "MindMap", "OPENAI", "gpt-5.4", "XML", "XML", "true", "false", "1", "6867", "0.0", "",
				"InstanceCount [success=true - Expected 10 got 10; count error=0 ] ReferenceCount [success=false - Expected 5 got 4; count error=1 ] ",
				"2398", "330", "2728");
		assertEquals(ExperimentCSVExporter.HEADER_COLUMNS.size(), row.size());
		assertEquals(List.of(
				"\t\ttimestamp: 2026-11-03T22:10:39 | id: run-id | run: 0 | metamodelName: MindMap | llmProvider: OPENAI | llmModelName: gpt-5.4"
						+ " | metamodelFormat: XML | modelFormat: XML | formatValid: yes | meetsSpecification: no | attempts: 1"
						+ " | durationMs: 6867 | temperature: 0.0 | inputTokens: 2398 | outputTokens: 330 | totalTokens: 2728",
				"\t\t[OK] InstanceCount Expected 10 got 10; count error=0",
				"\t\t[FAIL] ReferenceCount Expected 5 got 4; count error=1"),
				ConsoleProgress.result(row).lines().toList());
	}

	@Test
	void resultShowsTheErrorWhenThereIsOne() {
		List<String> row = new ArrayList<>(Collections.nCopies(ExperimentCSVExporter.HEADER_COLUMNS.size(), ""));
		row.set(ExperimentCSVExporter.HEADER_COLUMNS.indexOf("errorMessage"), "Invalid XML");
		assertEquals("\t\terrorMessage: Invalid XML", ConsoleProgress.result(row).lines().toList().get(1));
	}

	@Test
	void resultOmitsTheErrorOfARunWithoutErrors() {
		List<String> row = new ArrayList<>(Collections.nCopies(ExperimentCSVExporter.HEADER_COLUMNS.size(), ""));
		row.set(ExperimentCSVExporter.HEADER_COLUMNS.indexOf("errorMessage"), null);
		assertEquals(1, ConsoleProgress.result(row).lines().count());
	}
}
