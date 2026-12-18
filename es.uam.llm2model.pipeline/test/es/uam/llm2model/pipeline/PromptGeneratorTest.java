package es.uam.llm2model.pipeline;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import es.uam.llm2model.experiment.task.GenericInstancesTask;
import es.uam.llm2model.pipeline.format.RepresentationFormat;
import es.uam.llm2model.pipeline.formatter.FormatterFactory;
import es.uam.llm2model.testutil.TestMetamodels;

class PromptGeneratorTest {

    /** The format pairs that can be run: a formatter for the input and an extractor for the output. */
    static Stream<Arguments> formatPairs() {
        return Arrays.stream(RepresentationFormat.values()).filter(PromptGeneratorTest::hasFormatter)
            .map(f -> Arguments.of(f, f == RepresentationFormat.JSON ? RepresentationFormat.JAVA : f));
    }

    private static boolean hasFormatter(RepresentationFormat format) {
        try {
            FormatterFactory.from(format).create();
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("formatPairs")
    void promptContainsEverySection(RepresentationFormat input, RepresentationFormat output) {
        String metamodel = FormatterFactory.from(input).create().format(TestMetamodels.load("MindMap"));
        String task = new GenericInstancesTask(20, 19).build();

        String prompt = PromptGenerator.buildPrompt(metamodel, task, input, output);

        assertTrue(prompt.contains("Generate a valid instance model in " + output.getDisplayName() + " format."), prompt);
        assertTrue(prompt.contains(task.strip().lines().findFirst().orElseThrow()));
        assertTrue(prompt.contains(metamodel.strip().lines().findFirst().orElseThrow()));
        assertTrue(prompt.contains(input.getMetamodelRules().strip().lines().findFirst().orElseThrow()));
        assertTrue(prompt.contains(output.getModelRules().strip().lines().findFirst().orElseThrow()));
        assertFalse(prompt.contains("{{"), "unreplaced placeholder");
    }

    /**
     * The fixed text of the prompt says "top-level object", never "root", as a metamodel may have a
     * feature named root.
     */
    @ParameterizedTest
    @EnumSource(RepresentationFormat.class)
    void fixedTextSaysTopLevelObjectInsteadOfRoot(RepresentationFormat format) {
        String prompt = PromptGenerator.buildPrompt("METAMODEL", "TASK", format, format);

        assertFalse(Pattern.compile("(?i)\\broot\\b").matcher(prompt).find(), prompt);
        assertTrue(prompt.contains("exactly one top-level object"), prompt);
    }
}
