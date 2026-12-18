package es.uam.llm2model.pipeline.formatter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.stream.Stream;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

import es.uam.llm2model.pipeline.MetamodelPackages;
import es.uam.llm2model.pipeline.format.RepresentationFormat;
import es.uam.llm2model.pipeline.format.ToonSupport;
import es.uam.llm2model.testutil.TestMetamodels;

/**
 * Every formatter serializes every experiment metamodel; the JSON-based ones share one structure.
 * UML is left out of the structural comparisons, as its data types are unresolved proxies.
 */
class MetamodelFormattersTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    static boolean hasFormatter(RepresentationFormat format) {
        try {
            FormatterFactory.from(format).create();
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    static Stream<Arguments> formattersAndMetamodels() {
        return Arrays.stream(RepresentationFormat.values()).filter(MetamodelFormattersTest::hasFormatter)
            .flatMap(f -> TestMetamodels.names().stream().map(m -> Arguments.of(f, m)));
    }

    @ParameterizedTest(name = "{0} formats {1}")
    @MethodSource("formattersAndMetamodels")
    void formatsEveryMetamodel(RepresentationFormat format, String metamodelName) {
        EPackage metamodel = TestMetamodels.load(metamodelName);
        Formatter formatter = FormatterFactory.from(format).create();
        String text = formatter.format(metamodel);

        assertEquals(format, formatter.getFormat());
        assertFalse(text.isBlank());
        for (var c : MetamodelPackages.allClassifiers(metamodel)) {
            if (c instanceof EClass) assertTrue(text.contains(c.getName()), "missing class " + c.getName());
        }
    }

    /** Like the other formats, XMI gives the structure only: UML's OCL documentation and operations stay out. */
    @ParameterizedTest(name = "{0}")
    @org.junit.jupiter.params.provider.ValueSource(strings = {"UML", "ecore", "cpntools"})
    void xmiLeavesOutAnnotationsAndOperations(String metamodelName) {
        EPackage metamodel = TestMetamodels.load(metamodelName);
        String text = FormatterFactory.from(RepresentationFormat.XML).create().format(metamodel);

        // the tags: the Ecore metamodel has features named eAnnotations and eOperations
        assertFalse(text.contains("<eAnnotations"), "annotations in the XMI");
        assertFalse(text.contains("<eOperations"), "operations in the XMI");
        assertFalse(text.contains("oclIsKindOf"), "OCL in the XMI");
        assertTrue(text.contains("eStructuralFeatures"));
        // the metamodel itself keeps them, and stays in its resource
        assertTrue(metamodel.eResource() != null);
        var contents = metamodel.eAllContents();
        boolean annotated = false;
        while (contents.hasNext() && !annotated) annotated = contents.next() instanceof org.eclipse.emf.ecore.EAnnotation;
        assertTrue(annotated, "the metamodel lost its annotations");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("es.uam.llm2model.testutil.TestMetamodels#namesWithoutUml")
    void jsonCompactIsMinifiedJson(String metamodelName) throws Exception {
        EPackage metamodel = TestMetamodels.load(metamodelName);
        String json = FormatterFactory.from(RepresentationFormat.JSON).create().format(metamodel);
        String compact = FormatterFactory.from(RepresentationFormat.JSONCOMPACT).create().format(metamodel);

        assertEquals(JSON.readTree(json), JSON.readTree(compact));
        assertFalse(compact.contains("\n"));
        assertTrue(compact.length() < json.length());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("es.uam.llm2model.testutil.TestMetamodels#namesWithoutUml")
    void yamlHasTheJsonStructure(String metamodelName) throws Exception {
        EPackage metamodel = TestMetamodels.load(metamodelName);
        String json = FormatterFactory.from(RepresentationFormat.JSON).create().format(metamodel);
        String yaml = FormatterFactory.from(RepresentationFormat.YAML).create().format(metamodel);

        assertEquals(JSON.readTree(json), new ObjectMapper(new YAMLFactory()).readTree(yaml));
    }

    /** TOON is the JSON metamodel plus a "container" flag in every reference. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("es.uam.llm2model.testutil.TestMetamodels#namesWithoutUml")
    void toonIsJsonPlusContainerFlag(String metamodelName) throws Exception {
        EPackage metamodel = TestMetamodels.load(metamodelName);
        JsonNode toon = JSON.readTree(ToonSupport.toJson(FormatterFactory.from(RepresentationFormat.TOON).create().format(metamodel)));
        JsonNode json = JSON.readTree(FormatterFactory.from(RepresentationFormat.JSON).create().format(metamodel));

        for (JsonNode c : toon.path("metamodel").path("eClasses")) {
            EClass eClass = (EClass) MetamodelPackages.classifier(metamodel, c.path("name").asText());
            for (JsonNode r : c.path("references")) {
                EReference ref = (EReference) eClass.getEStructuralFeature(r.path("name").asText());
                assertTrue(r.has("container"), "missing container flag in " + ref.getName());
                assertEquals(ref.isContainer(), r.path("container").asBoolean(), eClass.getName() + "." + ref.getName());
                ((ObjectNode) r).remove("container");
            }
        }
        assertEquals(json, toon);
    }

    /** OOCodeMetamodel report: without the literals the LLM wrote CodeContainer.type "class" or "CONSTRUCTOR". */
    @ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(value = RepresentationFormat.class,
        names = {"XML", "JSON", "YAML", "JSONCOMPACT", "TOON", "FLEXMI", "RDF"})
    void everyFormatListsTheEnumLiterals(RepresentationFormat format) {
        String text = FormatterFactory.from(format).create().format(TestMetamodels.load("OOCodeMetamodel"));
        for (String literal : new String[] {"CLASS", "FUNCTION_COLLECTION", "SCRIPT", "POST_MINUSMINUS"}) {
            assertTrue(text.contains(literal), format + " lacks " + literal);
        }
    }

}
