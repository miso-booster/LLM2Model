package es.uam.llm2model.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.Stream;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import es.uam.llm2model.pipeline.extractor.ExtractorFactory;
import es.uam.llm2model.pipeline.format.RepresentationFormat;
import es.uam.llm2model.pipeline.format.validator.FormatValidatorFactory;
import es.uam.llm2model.testutil.TestMetamodels;

/**
 * Container references (opposites of containments) may be omitted; when given, they must name the
 * direct container.
 */
class ContainerReferencesTest {

    private static final EPackage HTML = TestMetamodels.load("234_006_006_HTML--116020717");

    private static EObject load(RepresentationFormat format, String text) {
        FormatValidatorFactory.from(format).create().validate(text, HTML);
        return ExtractorFactory.from(format).create().extract(text, HTML);
    }

    private static String messages(Throwable e) {
        StringBuilder sb = new StringBuilder();
        for (Throwable t = e; t != null; t = t.getCause()) sb.append(t.getMessage()).append(" | ");
        return sb.toString();
    }

    private static Object get(EObject object, String feature) {
        return object.eGet(object.eClass().getEStructuralFeature(feature));
    }

    /** body -> its single bodyElements object, which must still be the one with the given value. */
    private static void assertDivInBodyElements(EObject html) {
        EObject body = (EObject) get(html, "body");
        List<?> elements = (List<?>) get(body, "bodyElements");
        assertEquals(1, elements.size());
        EObject div = (EObject) elements.get(0);
        assertEquals("DIV", div.eClass().getName());
        assertTrue(((List<?>) get(body, "children")).isEmpty(), "a container reference moved the DIV");
        assertEquals("P", ((EObject) ((List<?>) get(div, "children")).get(0)).eClass().getName());
    }

    private static final String JSON = """
        {"instances": [{"id": "html1", "type": "HTML", "references": {
          "body": {"id": "body2", "type": "BODY", "attributes": {"value": "b"}, "references": {
            "html": "html1",
            "bodyElements": [{"id": "div3", "type": "DIV", "attributes": {"value": "d", "align": "c"},
              "references": {"body": "body2", "parent": %s,
                "children": [{"id": "p4", "type": "P", "attributes": {"value": "p"},
                  "references": {"parent": "div3"}}]}}]}}}}]}
        """;

    @Test
    void jsonAcceptsContainerReferencesToTheActualContainer() {
        assertDivInBodyElements(load(RepresentationFormat.JSON, JSON.formatted("\"body2\"")));
    }

    @Test
    void jsonAcceptsOmittedContainerReferences() {
        String text = JSON.formatted("\"body2\"").replace("\"html\": \"html1\",", "")
            .replace("\"body\": \"body2\", \"parent\": \"body2\",", "")
            .replace("\"references\": {\"parent\": \"div3\"}", "\"references\": {}");
        assertTrue(!text.contains("\"parent\"") && !text.contains("\"html\":"), text);
        assertDivInBodyElements(load(RepresentationFormat.JSON, text));
    }

    private static String extractError(RepresentationFormat format, String text) {
        RuntimeException e = assertThrows(RuntimeException.class, () -> ExtractorFactory.from(format).create().extract(text, HTML));
        return messages(e);
    }

    /** A container reference naming another object than the direct container is rejected. */
    @Test
    void jsonRejectsContainerReferencesToAnyOtherObject() {
        String error = extractError(RepresentationFormat.JSON, JSON.formatted("\"p4\""));
        assertTrue(error.contains("must name the object's direct container"), error);
    }

    /** The JSON run of the report set body = body5 on objects nested in a DIV: an ancestor. */
    @Test
    void jsonRejectsContainerReferencesToAnAncestor() {
        String text = JSON.formatted("\"body2\"").replace("\"references\": {\"parent\": \"div3\"}",
            "\"references\": {\"body\": \"body2\", \"parent\": \"div3\"}");
        String error = extractError(RepresentationFormat.JSON, text);
        assertTrue(error.contains("'body' of class P must name the object's direct container (a DIV), but it names another object, a BODY"), error);
    }

    /** The YAML run of the report set HEAD's parent (an HTMLElement) to the HTML object. */
    @Test
    void reportsAContainerReferenceToAnObjectOfTheWrongClass() {
        String error = extractError(RepresentationFormat.JSON, JSON.formatted("\"html1\""));
        assertTrue(error.contains("expects HTMLElement, but the target is a HTML"), error);
    }

    /** The JSON run of the report put a UL (a ListElement) in BODY's bodyElements. */
    @Test
    void jsonExtractorReportsAContainedObjectOfTheWrongClass() {
        String text = JSON.formatted("\"body2\"").replace("\"type\": \"DIV\"", "\"type\": \"UL\"");
        RuntimeException e = assertThrows(RuntimeException.class, () -> ExtractorFactory.from(RepresentationFormat.JSON)
            .create().extract(text, HTML));
        assertTrue(messages(e).contains("expects BODYElement, but the target is a UL"), messages(e));
    }

    /** A DIV in BODY's bodyElements containing a P; %1$s and %2$s are attributes of the DIV and the P. */
    private static final String XMI_TREE = """
        <HTML:HTML xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
            xmlns:HTML="http:///HTML.ecore" xmi:id="html1">
          <head xmi:id="head4" value="h"/>
          <body xmi:id="body2" value="b" background="x" bgcolor="x" text="x" link="x" alink="x" vlink="x">
            <bodyElements xsi:type="HTML:DIV" xmi:id="div3" value="d" align="c" %1$s>
              <children xsi:type="HTML:P" xmi:id="p4" value="p" %2$s/>
            </bodyElements>
          </body>
        </HTML:HTML>
        """;

    private static final String FLEXMI_TREE = """
        <?nsuri http:///HTML.ecore?>
        <HTML _id="html1">
          <head _id="head4" value="h"/>
          <body _id="body2" value="b" background="x" bgcolor="x" text="x" link="x" alink="x" vlink="x">
            <bodyElements>
              <DIV _id="div3" value="d" align="c" %1$s>
                <children><P _id="p4" value="p" %2$s/></children>
              </DIV>
            </bodyElements>
          </body>
        </HTML>
        """;

    static Stream<Arguments> xmlFormats() {
        return Stream.of(
            Arguments.of(RepresentationFormat.XML, XMI_TREE),
            Arguments.of(RepresentationFormat.FLEXMI, FLEXMI_TREE));
    }

    /** Omitted or naming the direct container. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("xmlFormats")
    void xmlFormatsAcceptConsistentOrOmittedContainerReferences(RepresentationFormat format, String tree) {
        assertDivInBodyElements(load(format, tree.formatted("", "")));
        assertDivInBodyElements(load(format, tree.formatted("parent=\"body2\" body=\"body2\"", "parent=\"div3\"")));
    }

    /** Container references naming an ancestor or another object are rejected in the XML formats. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("xmlFormats")
    void xmlFormatsRejectContainerReferencesToAnAncestorOrAnotherObject(RepresentationFormat format, String tree) {
        for (String text : List.of(tree.formatted("", "body=\"body2\""), tree.formatted("parent=\"p4\"", ""))) {
            RuntimeException e = assertThrows(RuntimeException.class, () -> load(format, text));
            assertTrue(messages(e).contains("must name the object's direct container"), messages(e));
        }
    }

    private static final String XMI = """
        <HTML:HTML xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
            xmlns:HTML="http:///HTML.ecore" xmi:id="html1">
          <head xmi:id="head4" value="h"/>
          <body xmi:id="body2" value="b" background="x" bgcolor="x" text="x" link="x" alink="x" vlink="x">
            <bodyElements xsi:type="HTML:%s" xmi:id="e3" value="d" align="c" action="a" method="m"/>
          </body>
        </HTML:HTML>
        """;

    /** No model can set both parent and body of a body element, so they are not required. */
    @Test
    void xmiDoesNotRequireEveryContainerReference() {
        EObject html = load(RepresentationFormat.XML, XMI.formatted("DIV").replace(" action=\"a\" method=\"m\"", ""));
        EObject div = (EObject) ((List<?>) get((EObject) get(html, "body"), "bodyElements")).get(0);
        assertSame(get(html, "body"), get(div, "body"));
    }

    @Test
    void xmiRejectsAnObjectOfTheWrongClassInAContainment() {
        RuntimeException e = assertThrows(RuntimeException.class, () -> FormatValidatorFactory.from(RepresentationFormat.XML)
            .create().validate(XMI.formatted("FORM").replace(" value=\"d\" align=\"c\"", ""), HTML));
        assertTrue(messages(e).contains("expects BODYElement, but the target is a FORM"), messages(e));
    }
}
