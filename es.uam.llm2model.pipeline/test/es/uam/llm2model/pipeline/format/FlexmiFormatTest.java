package es.uam.llm2model.pipeline.format;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import es.uam.llm2model.pipeline.extractor.ExtractorFactory;
import es.uam.llm2model.pipeline.format.validator.FormatValidatorFactory;
import es.uam.llm2model.testutil.GenericModel;
import es.uam.llm2model.testutil.ModelWriters;
import es.uam.llm2model.testutil.TestMetamodels;

/** Flexmi is loaded in strict mode: approximate matches are errors and no code is executed. */
class FlexmiFormatTest {

    private static final RepresentationFormat F = RepresentationFormat.FLEXMI;

    private static final String OK = """
        <?nsuri http://mindmap/0.1?>
        <Map name="Plan">
          <root _id="c1" name="Modelling" relatedTo="c3">
            <subConcepts _id="c2" name="EMF" relatedTo="c1, c3"/>
            <subConcepts>
              <Concept _id="c3" name="Xtext"/>
            </subConcepts>
          </root>
        </Map>
        """;

    private static EObject load(String text, EPackage metamodel) {
        FormatValidatorFactory.from(F).create().validate(text, metamodel);
        return ExtractorFactory.from(F).create().extract(text, metamodel);
    }

    private static EPackage mindMap() {
        return TestMetamodels.load("MindMap");
    }

    static Stream<Arguments> metamodelsAndStyles() {
        return TestMetamodels.namesWithoutUml().stream().flatMap(m -> Stream.of(Arguments.of(m, false), Arguments.of(m, true)));
    }

    @ParameterizedTest(name = "{0}, class tags={1}")
    @MethodSource("metamodelsAndStyles")
    void roundTripKeepsTheModel(String metamodelName, boolean classTags) {
        EPackage metamodel = TestMetamodels.load(metamodelName);
        EObject original = GenericModel.build(metamodel);
        String text = ModelWriters.toFlexmi(original, classTags);
        assertTrue(EcoreUtil.equals(original, load(text, metamodel)), "extracted model differs from the original:\n" + text);
    }

    static Stream<Arguments> validVariants() {
        return Stream.of(
            Arguments.of("canonical (_id refs, wrapper)", OK, 4),
            Arguments.of("no nsuri processing instruction", OK.replace("<?nsuri http://mindmap/0.1?>\n", ""), 4),
            Arguments.of("name-based references", """
                <Map name="Plan"><root name="Modelling" relatedTo="Xtext"><subConcepts name="EMF" relatedTo="Modelling, Xtext"/><subConcepts name="Xtext"/></root></Map>""", 4),
            Arguments.of("class-name tag inferring the containment", """
                <Map name="Plan"><Concept name="Modelling"><Concept name="EMF"/></Concept></Map>""", 3),
            Arguments.of("XML comment", OK.replace("<root", "<!-- a comment -->\n  <root"), 4),
            Arguments.of("duplicate names, references by _id", """
                <Map name="P"><root _id="r" name="A" relatedTo="x"><subConcepts _id="x" name="B"/><subConcepts _id="y" name="B"/></root></Map>""", 4));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("validVariants")
    void acceptsValidVariants(String description, String text, int objects) {
        assertEquals(objects, TestMetamodels.count(load(text, mindMap())));
    }

    static Stream<Arguments> invalidVariants() {
        return Stream.of(
            Arguments.of("lower-case class tag", OK.replace("<Map", "<map").replace("</Map>", "</map>")),
            Arguments.of("misspelled containment tag", OK.replace("<subConcepts _id=\"c2\"", "<subConcept _id=\"c2\"")),
            Arguments.of("misspelled attribute", OK.replace("name=\"EMF\"", "nme=\"EMF\"")),
            Arguments.of("case-mismatched attribute", OK.replace("name=\"EMF\"", "Name=\"EMF\"")),
            Arguments.of("unknown attribute", OK.replace("name=\"EMF\"", "name=\"EMF\" colour=\"red\"")),
            Arguments.of("containment written as attribute", OK.replace("<Map name=\"Plan\">", "<Map name=\"Plan\" root=\"c1\">")),
            Arguments.of("unresolved reference", OK.replace("relatedTo=\"c3\"", "relatedTo=\"c9\"")),
            Arguments.of("ambiguous _id", OK.replace("_id=\"c3\"", "_id=\"c2\"").replace("relatedTo=\"c1, c3\"", "relatedTo=\"c1\"").replace("relatedTo=\"c3\"", "relatedTo=\"c2\"")),
            Arguments.of("ambiguous name-based id", "<Map name=\"P\"><root name=\"A\" relatedTo=\"B\"><subConcepts name=\"B\"/><subConcepts name=\"B\"/></root></Map>"),
            Arguments.of("qualified id", OK.replace("relatedTo=\"c3\"", "relatedTo=\"c1.c3\"")),
            Arguments.of("wildcard reference", OK.replace("relatedTo=\"c3\"", "relatedTo=\"*\"")),
            Arguments.of("empty containment wrapper", OK.replace("<subConcepts _id=\"c2\" name=\"EMF\" relatedTo=\"c1, c3\"/>", "<subConcepts/>")),
            Arguments.of("wrong nsuri", OK.replace("http://mindmap/0.1", "http://other/1")),
            Arguments.of("malformed XML", OK.replace("</root>", "")),
            Arguments.of("YAML flavour", "Map:\n  name: Plan\n"),
            Arguments.of("two root objects", "<_><Map name=\"a\"/><Map name=\"b\"/></_>"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidVariants")
    void rejectsApproximateOrInvalidModels(String description, String text) {
        assertThrows(RuntimeException.class, () -> load(text, mindMap()));
    }

    // ==========================
    // Security: EOL, templates, includes and external entities are rejected
    // ==========================

    @Test
    void rejectsCodeExecutionAndFileAccess(@TempDir Path dir) throws IOException {
        Path secret = Files.writeString(dir.resolve("secret.txt"), "TOP-SECRET");
        Path marker = dir.resolve("pwned");
        String eol = "new Native('java.io.File')('" + marker.toString().replace("\\", "/") + "').createNewFile()";
        String[] attacks = {
            OK.replace("<Map", "<?eol x.eol?>\n<Map"),
            OK.replace("<root", "<:init>" + eol + "</:init>\n  <root"),
            OK.replace("name=\"EMF\"", ":name=\"" + eol.replace("'", "&apos;") + "\""),
            "<_><:template name=\"t\"><content><Map/></content></:template><t/></_>",
            OK.replace("<Map", "<?include " + secret.toUri() + "?>\n<Map"),
            OK.replace("<Map", "<?import " + secret.toUri() + "?>\n<Map"),
            OK.replace("name=\"EMF\"", "name_=\"" + secret.toUri() + "\""),
            OK.replace("name=\"EMF\"", "name=\"EMF\" var=\"x\""),
            "<?xml version=\"1.0\"?><!DOCTYPE m [<!ENTITY x SYSTEM \"" + secret.toUri() + "\">]><Map name=\"&x;\"/>",
            OK.replace("<Map name", "<Map xmlns:e=\"urn:x\" name") };
        for (String attack : attacks) {
            assertThrows(RuntimeException.class, () -> load(attack, mindMap()), attack);
        }
        assertFalse(Files.exists(marker), "EOL code was executed");
    }

    // ==========================
    // Prompt examples
    // ==========================

    @Test
    void promptModelExampleLoadsAgainstLibrary() {
        String prompt = F.getModelRules().stripIndent();
        String example = prompt.substring(prompt.lastIndexOf("<?nsuri"));
        assertEquals(5, TestMetamodels.count(FlexmiSupport.load(example, TestMetamodels.library()).getContents().get(0)));
    }

    @Test
    void promptMetamodelExampleIsTheFormatterOutput() {
        String prompt = F.getMetamodelRules().stripIndent();
        String example = prompt.substring(prompt.lastIndexOf("<?nsuri"));
        String generated = es.uam.llm2model.pipeline.formatter.FormatterFactory.from(F).create().format(TestMetamodels.library());
        assertEquals(generated.strip(), example.strip());
    }
}
