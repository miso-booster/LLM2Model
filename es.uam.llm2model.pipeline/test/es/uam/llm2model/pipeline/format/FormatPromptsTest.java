package es.uam.llm2model.pipeline.format;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import es.uam.llm2model.pipeline.MetamodelPackages;
import es.uam.llm2model.pipeline.extractor.ExtractorFactory;
import es.uam.llm2model.pipeline.format.validator.FormatValidatorFactory;
import es.uam.llm2model.pipeline.formatter.FormatterFactory;
import es.uam.llm2model.testutil.TestMetamodels;

/** The prompt instructions of each format. */
class FormatPromptsTest {

    /** Common words that are also feature names of some experiment metamodel. */
    private static final Set<String> COMMON_WORDS = Set.of("description", "condition", "output", "input", "label",
        "title", "action", "event", "states", "pages", "buttons", "fields", "nodes", "edges", "before", "ecore", "parent");

    /** Metamodels whose names are general modelling and programming vocabulary (see below). */
    private static final Set<String> GENERIC_VOCABULARY = Set.of("KDM", "OOCodeMetamodel", "SkiQL", "uSchema",
        "223_005_096_sqlmodel--1175788558", "234_006_006_HTML--116020717", "307_007_025_PetriNet--1022445456",
        "BPMN20", "apromore", "cpntools",
        "ecore");	// the metamodel of metamodels: its names (EClass, containment, eOpposite...) are those the prompts explain

    @ParameterizedTest
    @EnumSource(RepresentationFormat.class)
    void everyFormatHasInstructions(RepresentationFormat format) {
        assertFalse(format.getMetamodelRules().isBlank());
        assertFalse(format.getModelRules().isBlank());
        assertFalse(format.getDisplayName().isBlank());
    }

    /** The JSON-based formats say how to write a multi-valued attribute (as Flexmi and RDF do). */
    @ParameterizedTest
    @EnumSource(names = { "JSON", "JSONCOMPACT", "YAML", "TOON" })
    void jsonFamilyWritesMultiValuedAttributesAsArrays(RepresentationFormat format) {
        assertTrue(format.getModelRules().contains("- Multi-valued attributes (upperBound "), format.name());
        assertTrue(format.getModelRules().contains("are ALWAYS arrays of"), format.name());
    }

    /**
     * The prompts must not mention names of the experiment metamodels, except those that are general
     * modelling vocabulary.
     */
    @ParameterizedTest
    @EnumSource(names = { "JSONCOMPACT", "YAML", "TOON", "RDF", "FLEXMI" })
    void instructionsDoNotDependOnTheExperimentMetamodels(RepresentationFormat format) {
        String prompt = format.getMetamodelRules() + format.getModelRules();
        List<String> found = new ArrayList<>();
        for (String metamodelName : TestMetamodels.namesWithoutUml().stream().filter(n -> !GENERIC_VOCABULARY.contains(n)).toList()) {
            for (EClassifier c : MetamodelPackages.allClassifiers(TestMetamodels.load(metamodelName))) {
                List<String> names = new ArrayList<>(List.of(c.getName()));
                if (c instanceof EClass k) k.getEStructuralFeatures().forEach(f -> names.add(f.getName()));
                for (String n : names) {
                    if (n.length() < 5 || COMMON_WORDS.contains(n)) continue;
                    if (Pattern.compile("\\b" + Pattern.quote(n) + "\\b").matcher(prompt).find()) found.add(metamodelName + "." + n);
                }
            }
        }
        assertEquals(List.of(), found);
    }

    // ==========================
    // TOON
    // ==========================

    private static final RepresentationFormat TOON = RepresentationFormat.TOON;

    @Test
    void toonDocumentedHeadersAreTheGeneratedOnes() {
        Set<String> documented = new TreeSet<>();
        Matcher m = Pattern.compile("(attributes|references)\\[N\\](\\{[^}]*\\})").matcher(TOON.getMetamodelRules());
        while (m.find()) documented.add(m.group(1) + m.group(2));

        Set<String> generated = new TreeSet<>();
        for (String name : TestMetamodels.names()) {
            String toon = FormatterFactory.from(TOON).create().format(TestMetamodels.load(name));
            Matcher h = Pattern.compile("(attributes|references)\\[\\d+\\](\\{[^}]*\\}):").matcher(toon);
            while (h.find()) generated.add(h.group(1) + h.group(2));
        }
        assertEquals(generated, documented);
    }

    @Test
    void toonDocumentsTheUnboundedValueOfTheInput() {
        String prompt = TOON.getMetamodelRules();
        String toon = FormatterFactory.from(TOON).create().format(TestMetamodels.load("MindMap"));
        assertTrue(toon.contains(",*,"), "the formatter writes * for unbounded upper bounds");
        assertTrue(prompt.contains("upperBound = * means unlimited multiplicity"));
        assertFalse(prompt.contains("-1 means unlimited"));
    }

    @Test
    void toonMetamodelExampleIsTheFormatterOutput() {
        String prompt = TOON.getMetamodelRules().stripIndent();
        String example = prompt.substring(prompt.lastIndexOf("metamodel:\n  name:"));
        example = example.substring(0, example.indexOf("\n\n"));
        assertEquals(FormatterFactory.from(TOON).create().format(TestMetamodels.library()).strip(), example.strip());
    }

    @Test
    void toonModelExampleLoadsAgainstLibrary() {
        String prompt = TOON.getModelRules().stripIndent();
        String example = prompt.substring(prompt.lastIndexOf("instances[1]:"));
        EPackage library = TestMetamodels.library();
        FormatValidatorFactory.from(TOON).create().validate(example, library);
        EObject root = ExtractorFactory.from(TOON).create().extract(example, library);
        assertEquals(5, TestMetamodels.count(root));
    }

    @Test
    void toonSchemaSnippetsAreValidToon() {
        String metamodelPrompt = TOON.getMetamodelRules().stripIndent();
        String modelPrompt = TOON.getModelRules().stripIndent();
        for (String[] snippet : new String[][] {
            { metamodelPrompt, "metamodel:\n  name: MetamodelName" },
            { modelPrompt, "instances[1]:\n  - id: string-identifier" } }) {
            int start = snippet[0].indexOf(snippet[1]);
            assertTrue(start >= 0, "snippet not found: " + snippet[1]);
            String toon = snippet[0].substring(start, snippet[0].indexOf("\n\n", start)).replace("[N]", "[1]");
            ToonSupport.toJson(toon);
        }
    }

    @Test
    void toonIndentationExampleIsValidToon() {
        String prompt = TOON.getModelRules().stripIndent();
        int start = prompt.indexOf("    children[2]:");
        assertTrue(start >= 0);
        String example = String.join("\n", prompt.substring(start).lines()
            .takeWhile(l -> l.startsWith("    ")).map(l -> l.substring(4)).toList());
        assertTrue(ToonSupport.toJson(example).contains("\"children\":[{\"id\":\"b\""));
    }
}
