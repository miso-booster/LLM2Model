package es.uam.llm2model.experiment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

/** The exceptions are those of the HTML (234_006_006_HTML) and SkiQL reports. */
class ErrorSummaryTest {

    @Test
    void joinsTheMessagesDownToTheRootCause() {
        Exception e = new RuntimeException("Error validating JSON model",
            new RuntimeException("Invalid reference 'body' in UL"));
        assertEquals("Error validating JSON model: Invalid reference 'body' in UL", ErrorSummary.summarize(e));
    }

    @Test
    void skipsWrappersThatRepeatTheirCause() {
        Exception root = new NullPointerException("Cannot invoke \"EStructuralFeature.getFeatureID()\" because \"feature\" is null");
        Exception e = new RuntimeException("Generated genModel method failed", new RuntimeException(root));
        assertEquals("Generated genModel method failed: Cannot invoke \"EStructuralFeature.getFeatureID()\" because \"feature\" is null",
            ErrorSummary.summarize(e));
    }

    @Test
    void keepsTheFirstDetailOfAMultiLineMessageAndShortensEmfObjects() {
        Exception e = new RuntimeException("Error validating XMI model", new RuntimeException("""
            EMF validation failed:
            - The required feature 'parent' of 'org.eclipse.emf.ecore.impl.DynamicEObjectImpl/http:///HTML.ecore#HEAD@2c0d29db{dummy.xmi#head2}' must be set
            - The required feature 'parent' of 'org.eclipse.emf.ecore.impl.DynamicEObjectImpl/http:///HTML.ecore#TITLE@57c5fdf9{dummy.xmi#title3}' must be set
            - The required feature 'body' of 'org.eclipse.emf.ecore.impl.DynamicEObjectImpl/http:///HTML.ecore#P@5a485d22{dummy.xmi#p7}' must be set
            """));
        assertEquals("Error validating XMI model: EMF validation failed: The required feature 'parent' of HEAD 'head2' must be set (and 2 more)",
            ErrorSummary.summarize(e));
    }

    @Test
    void shortensEClassDescriptions() {
        Exception e = new RuntimeException("Error parsing YAML EMF model", new ClassCastException(
            "The value of type 'org.eclipse.emf.ecore.impl.EClassImpl@90c5ddf (name: HTML) (instanceClassName: null) (abstract: false, interface: false)'"
            + " must be of type 'org.eclipse.emf.ecore.impl.EClassImpl@57b3fe4e (name: HTMLElement) (instanceClassName: null) (abstract: false, interface: false)'"));
        assertEquals("Error parsing YAML EMF model: The value of type HTML must be of type HTMLElement", ErrorSummary.summarize(e));
    }

    /** JSONCompact of the SkiQL report. */
    @Test
    void shortensJacksonLocations() throws Exception {
        Exception parse = assertThrows(Exception.class, () -> new ObjectMapper().readTree("{\"a\":1,{}}"));
        String summary = ErrorSummary.summarize(new RuntimeException("Error validating JSONCompact model", parse));
        assertEquals("Error validating JSONCompact model: Unexpected character ('{' (code 123)):"
            + " was expecting double-quote to start field name (line 1, column 8)", summary);
    }

    @Test
    void namesTheExceptionClassWhenThereIsNoMessage() {
        assertEquals("Error parsing TOON EMF model: IllegalStateException",
            ErrorSummary.summarize(new RuntimeException("Error parsing TOON EMF model", new IllegalStateException())));
        assertTrue(ErrorSummary.summarize(new RuntimeException("x".repeat(1000))).length() <= 400);
    }
}
