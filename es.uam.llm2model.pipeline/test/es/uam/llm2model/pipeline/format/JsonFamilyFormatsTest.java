package es.uam.llm2model.pipeline.format;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.Stream;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

import es.uam.llm2model.pipeline.extractor.ExtractorFactory;
import es.uam.llm2model.pipeline.format.validator.FormatValidatorFactory;
import es.uam.llm2model.testutil.GenericModel;
import es.uam.llm2model.testutil.ModelWriters;
import es.uam.llm2model.testutil.TestMetamodels;

/**
 * JSON, JSON Compact, YAML and TOON share the same data model: their validators and extractors must
 * accept and reject the same models.
 */
class JsonFamilyFormatsTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    /** The model document written in the given format. */
    static String write(RepresentationFormat format, ObjectNode document) {
        try {
            return switch (format) {
                case JSON -> JSON.writerWithDefaultPrettyPrinter().writeValueAsString(document);
                case JSONCOMPACT -> JSON.writeValueAsString(document);
                case YAML -> YAML.writeValueAsString(document);
                case TOON -> ToonSupport.fromJson(JSON.writeValueAsString(document));
                default -> throw new IllegalArgumentException(format.name());
            };
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    static EObject load(RepresentationFormat format, String text, EPackage metamodel) {
        FormatValidatorFactory.from(format).create().validate(text, metamodel);
        return ExtractorFactory.from(format).create().extract(text, metamodel);
    }

    static Stream<Arguments> formatsAndMetamodels() {
        return Stream.of(RepresentationFormat.JSON, RepresentationFormat.JSONCOMPACT, RepresentationFormat.YAML, RepresentationFormat.TOON)
            .flatMap(f -> TestMetamodels.namesWithoutUml().stream().map(m -> Arguments.of(f, m)));
    }

    @ParameterizedTest(name = "{0} round trip on {1}")
    @MethodSource("formatsAndMetamodels")
    void roundTripKeepsTheModel(RepresentationFormat format, String metamodelName) {
        EPackage metamodel = TestMetamodels.load(metamodelName);
        EObject original = GenericModel.build(metamodel);
        String text = write(format, ModelWriters.toJsonTree(original));

        EObject extracted = load(format, text, metamodel);

        assertEquals(TestMetamodels.count(original), TestMetamodels.count(extracted));
        assertTrue(EcoreUtil.equals(original, extracted), "extracted model differs from the original:\n" + text);
    }

    /** A multi-valued attribute written as a single value is read as a list of one. */
    @ParameterizedTest
    @EnumSource(names = { "JSON", "JSONCOMPACT", "YAML", "TOON" })
    void acceptsASingleValueInAMultiValuedAttribute(RepresentationFormat format) throws JsonProcessingException {
        EPackage metamodel = TestMetamodels.load("Adapters");
        ObjectNode document = (ObjectNode) JSON.readTree("""
            {"instances":[{"id":"m1","type":"AdapterModel","attributes":{"name":"M","transformation":"t"},"references":{
              "adapters":[{"id":"a2","type":"Adapter","attributes":{"name":"A","rules":"only rule"}}]}}]}""");

        EObject root = load(format, write(format, document), metamodel);

        EObject adapter = (EObject) ((List<?>) root.eGet(root.eClass().getEStructuralFeature("adapters"))).get(0);
        assertEquals(List.of("only rule"), adapter.eGet(adapter.eClass().getEStructuralFeature("rules")));
    }

    // ==========================
    // Rejections (same for every format)
    // ==========================

    /** Library model: lib1 contains book b1 and member m1, who borrowed b1. */
    private static ObjectNode libraryDocument() {
        try {
            return (ObjectNode) JSON.readTree("""
                {"instances":[{"id":"lib1","type":"Library","attributes":{"name":"L"},"references":{
                  "books":[{"id":"b1","type":"Book","attributes":{"title":"A"}}],
                  "members":[{"id":"m1","type":"Member","attributes":{"name":"M"},"references":{"borrowedBooks":["b1"]}}]}}]}""");
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ObjectNode library(ObjectNode document) {
        return (ObjectNode) document.get("instances").get(0);
    }

    private static ObjectNode member(ObjectNode document) {
        return (ObjectNode) library(document).get("references").get("members").get(0);
    }

    @ParameterizedTest
    @EnumSource(names = { "JSON", "JSONCOMPACT", "YAML", "TOON" })
    void acceptsTheLibraryModel(RepresentationFormat format) {
        EObject root = load(format, write(format, libraryDocument()), TestMetamodels.library());
        assertEquals(3, TestMetamodels.count(root));
    }

    @ParameterizedTest
    @EnumSource(names = { "JSON", "JSONCOMPACT", "YAML", "TOON" })
    void rejectsUnknownClass(RepresentationFormat format) {
        ObjectNode document = libraryDocument();
        member(document).put("type", "Reader");
        assertRejected(format, write(format, document));
    }

    @ParameterizedTest
    @EnumSource(names = { "JSON", "JSONCOMPACT", "YAML", "TOON" })
    void rejectsUnknownAttribute(RepresentationFormat format) {
        ObjectNode document = libraryDocument();
        ((ObjectNode) member(document).get("attributes")).put("age", "30");
        assertRejected(format, write(format, document));
    }

    @ParameterizedTest
    @EnumSource(names = { "JSON", "JSONCOMPACT", "YAML", "TOON" })
    void rejectsUnknownReference(RepresentationFormat format) {
        ObjectNode document = libraryDocument();
        ((ObjectNode) member(document).get("references")).putArray("friends").add("m1");
        assertRejected(format, write(format, document));
    }

    @ParameterizedTest
    @EnumSource(names = { "JSON", "JSONCOMPACT", "YAML", "TOON" })
    void rejectsMultiValuedReferenceWithoutArray(RepresentationFormat format) {
        ObjectNode document = libraryDocument();
        ((ObjectNode) member(document).get("references")).put("borrowedBooks", "b1");
        assertRejected(format, write(format, document));
    }

    @ParameterizedTest
    @EnumSource(names = { "JSON", "JSONCOMPACT", "YAML", "TOON" })
    void rejectsMissingInstances(RepresentationFormat format) {
        ObjectNode document = JSON.createObjectNode();
        document.set("objects", libraryDocument().get("instances"));
        assertRejected(format, write(format, document));
    }

    @ParameterizedTest
    @EnumSource(names = { "JSON", "JSONCOMPACT", "YAML", "TOON" })
    void rejectsDanglingCrossReference(RepresentationFormat format) {
        ObjectNode document = libraryDocument();
        ((ObjectNode) member(document).get("references")).putArray("borrowedBooks").add("b9");
        assertRejected(format, write(format, document));
    }

    /** A key written twice in the same object must not silently keep only the last value. */
    static Stream<Arguments> duplicatedKeys() {
        String json = """
            {"instances":[{"id":"lib1","type":"Library","attributes":{"name":"L"},"references":{
              "books":[{"id":"b1","type":"Book","attributes":{"title":"A"}}],
              "members":[{"id":"m1","type":"Member","attributes":{"name":"M"}}]}}]}""";
        String yaml = """
            instances:
              - id: lib1
                type: Library
                attributes:
                  name: L
                references:
                  books:
                    - id: b1
                      type: Book
                  members:
                    - id: m1
                      type: Member
            """;
        String toon = """
            instances[1]:
              - id: lib1
                type: Library
                attributes:
                  name: L
                references:
                  books[1]:
                    - id: b1
                      type: Book
                  members[1]:
                    - id: m1
                      type: Member
            """;
        return Stream.of(
            Arguments.of(RepresentationFormat.JSON, json.replace("\"members\":", "\"books\":[],\"members\":")),
            Arguments.of(RepresentationFormat.JSON, json.replace("\"name\":\"L\"", "\"name\":\"L\",\"name\":\"X\"")),
            Arguments.of(RepresentationFormat.JSONCOMPACT, json.replaceAll("\\s+", "").replace("\"members\":", "\"books\":[],\"members\":")),
            Arguments.of(RepresentationFormat.YAML, yaml.replace("      members:", "      books: []\n      members:")),
            Arguments.of(RepresentationFormat.YAML, yaml.replace("      name: L\n", "      name: L\n      name: X\n")),
            Arguments.of(RepresentationFormat.TOON, toon.replace("      members[1]:", "      books: []\n      members[1]:")),
            Arguments.of(RepresentationFormat.TOON, toon.replace("      name: L\n", "      name: L\n      name: X\n")));
    }

    @ParameterizedTest(name = "{0}: {index}")
    @MethodSource("duplicatedKeys")
    void rejectsDuplicatedKeys(RepresentationFormat format, String text) {
        assertRejected(format, text);
    }

    static Stream<Arguments> malformedTexts() {
        return Stream.of(
            Arguments.of(RepresentationFormat.JSON, "{\"instances\":[{\"type\":\"Library\"}"),
            Arguments.of(RepresentationFormat.JSONCOMPACT, "{\"instances\":[{\"type\":\"Library\"}]]}"),
            Arguments.of(RepresentationFormat.YAML, "instances:\n  - type: Library\n   attributes: {"),
            // declared length does not match the items
            Arguments.of(RepresentationFormat.TOON, "instances[2]:\n  - type: Library\n"),
            // sibling written two spaces too deep
            Arguments.of(RepresentationFormat.TOON, """
                instances[1]:
                  - type: Library
                    references:
                      books[2]:
                        - type: Book
                          - type: Book
                """));
    }

    @ParameterizedTest(name = "{0}: {index}")
    @MethodSource("malformedTexts")
    void rejectsMalformedSyntax(RepresentationFormat format, String text) {
        assertRejected(format, text);
    }

    private static void assertRejected(RepresentationFormat format, String text) {
        EPackage metamodel = TestMetamodels.library();
        assertThrows(RuntimeException.class, () -> load(format, text, metamodel), "accepted:\n" + text);
    }

    @ParameterizedTest
    @EnumSource(names = { "JSON", "JSONCOMPACT", "YAML", "TOON" })
    void extractorAloneAlsoRejectsDuplicatedKeys(RepresentationFormat format) {
        List<Arguments> cases = duplicatedKeys().filter(a -> a.get()[0] == format).toList();
        for (Arguments a : cases) {
            String text = (String) a.get()[1];
            assertThrows(RuntimeException.class, () -> ExtractorFactory.from(format).create().extract(text, TestMetamodels.library()));
        }
    }
}
