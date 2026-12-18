package es.uam.llm2model.pipeline.format;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import es.uam.llm2model.pipeline.extractor.ExtractorFactory;
import es.uam.llm2model.pipeline.format.validator.FormatValidatorFactory;
import es.uam.llm2model.testutil.TestMetamodels;

/** In the JSON-like formats, a containment reference holds embedded objects and a cross reference holds IDs. */
class ReferenceValuesTest {

    private static final EPackage LIBRARY = TestMetamodels.library();

    private static final String CONTAINMENT_AS_ID = """
        {"instances": [{"id": "lib1", "type": "Library", "references": {
          "members": [{"id": "m1", "type": "Member"}], "books": %s}}]}
        """;

    private static final String CROSS_REFERENCE_AS_OBJECT = """
        {"instances": [{"id": "lib1", "type": "Library", "references": {
          "books": [{"id": "b1", "type": "Book", "references": {"borrowedBy": {"id": "m1", "type": "Member"}}}]}}]}
        """;

    private static String messages(Throwable e) {
        StringBuilder sb = new StringBuilder();
        for (Throwable t = e; t != null; t = t.getCause()) sb.append(t.getMessage()).append(" | ");
        return sb.toString();
    }

    @ParameterizedTest
    @EnumSource(value = RepresentationFormat.class, names = {"JSON", "YAML"})
    void validatorRejectsAnIdInAContainment(RepresentationFormat format) {
        Exception e = assertThrows(RuntimeException.class, () -> FormatValidatorFactory.from(format).create()
            .validate(CONTAINMENT_AS_ID.formatted("[\"m1\"]"), LIBRARY));
        assertTrue(messages(e).contains("Containment reference 'books' of Library must hold embedded objects, but it holds the id 'm1'"),
            messages(e));
    }

    @Test
    void extractorRejectsAnIdInAContainment() {
        Exception e = assertThrows(RuntimeException.class, () -> ExtractorFactory.from(RepresentationFormat.YAML).create()
            .extract(CONTAINMENT_AS_ID.formatted("[\"m1\"]"), LIBRARY));
        assertTrue(messages(e).contains("Containment reference 'books' of Library must hold embedded objects"), messages(e));
    }

    @ParameterizedTest
    @EnumSource(value = RepresentationFormat.class, names = {"JSON", "YAML"})
    void validatorRejectsAnEmbeddedObjectInACrossReference(RepresentationFormat format) {
        Exception e = assertThrows(RuntimeException.class, () -> FormatValidatorFactory.from(format).create()
            .validate(CROSS_REFERENCE_AS_OBJECT, LIBRARY));
        assertTrue(messages(e).contains("Reference 'borrowedBy' of Book is not a containment: it must hold ids, but it holds an embedded object"),
            messages(e));
    }

    @Test
    void extractorRejectsAnEmbeddedObjectInACrossReference() {
        Exception e = assertThrows(RuntimeException.class, () -> ExtractorFactory.from(RepresentationFormat.JSON).create()
            .extract(CROSS_REFERENCE_AS_OBJECT, LIBRARY));
        assertTrue(messages(e).contains("Reference 'borrowedBy' of Book is not a containment"), messages(e));
    }

    @Test
    void nullItemsOfReferenceListsAreIgnored() {
        String text = CONTAINMENT_AS_ID.formatted("[null, {\"id\": \"b1\", \"type\": \"Book\"}]");
        FormatValidatorFactory.from(RepresentationFormat.JSON).create().validate(text, LIBRARY);
        EObject library = ExtractorFactory.from(RepresentationFormat.JSON).create().extract(text, LIBRARY);
        assertEquals(1, ((List<?>) library.eGet(library.eClass().getEStructuralFeature("books"))).size());
    }
}
