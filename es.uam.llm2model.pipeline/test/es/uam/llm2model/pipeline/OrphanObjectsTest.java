package es.uam.llm2model.pipeline;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

import es.uam.llm2model.pipeline.extractor.ExtractorFactory;
import es.uam.llm2model.pipeline.format.RepresentationFormat;
import es.uam.llm2model.pipeline.format.ToonSupport;
import es.uam.llm2model.pipeline.format.validator.FormatValidatorFactory;
import es.uam.llm2model.testutil.TestMetamodels;

/** An object outside the containment tree of the top-level object is rejected. */
class OrphanObjectsTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final EPackage METAMODEL = TestMetamodels.load("apromore");

    private static final String JSON_MODEL = """
        {"instances":[
         {"id":"p1","type":"CanonicalProcess","references":{"nets":["n2"],"root":{"id":"n2","type":"Net","references":{"nodes":[{"id":"t3","type":"Task"}]}}}},
         {"id":"n4","type":"Net","references":{"nodes":[{"id":"t5","type":"Task"}]}}
        ]}
        """;

    private static final String XMI_MODEL = """
        <?xml version="1.0" encoding="UTF-8"?>
        <xmi:XMI xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xmlns:a="apromore">
          <a:CanonicalProcess xmi:id="p1" nets="n2"><root xmi:id="n2"><nodes xsi:type="a:Task" xmi:id="t3"/></root></a:CanonicalProcess>
          <a:Net xmi:id="n4"><nodes xsi:type="a:Task" xmi:id="t5"/></a:Net>
        </xmi:XMI>
        """;

    private static final String RDF_MODEL = """
        @prefix mm: <apromore#> .
        @prefix : <http://example.org/model#> .
        :p1 a mm:CanonicalProcess ; mm:root :n2 ; mm:nets :n2 .
        :n2 a mm:Net ; mm:nodes :t3 .
        :t3 a mm:Task .
        :n4 a mm:Net ; mm:nodes :t5 .
        :t5 a mm:Task .
        """;

    private static final String FLEXMI_MODEL = """
        <?nsuri apromore?>
        <CanonicalProcess _id="p1" nets="n2"><root _id="n2"><Task _id="t3"/></root></CanonicalProcess>
        <Net _id="n4"><Task _id="t5"/></Net>
        """;

    private static String model(RepresentationFormat format) throws JsonProcessingException {
        JsonNode tree = JSON.readTree(JSON_MODEL);
        return switch (format) {
            case XML -> XMI_MODEL;
            case JSON -> JSON_MODEL;
            case JSONCOMPACT -> JSON.writeValueAsString(tree);
            case YAML -> new ObjectMapper(new YAMLFactory()).writeValueAsString(tree);
            case TOON -> ToonSupport.fromJson(JSON.writeValueAsString(tree));
            case RDF -> RDF_MODEL;
            case FLEXMI -> FLEXMI_MODEL;
            default -> throw new IllegalArgumentException(format.name());
        };
    }

    private static EObject load(RepresentationFormat format, String text) {
        FormatValidatorFactory.from(format).create().validate(text, METAMODEL);
        return ExtractorFactory.from(format).create().extract(text, METAMODEL);
    }

    @ParameterizedTest
    @EnumSource(names = { "XML", "JSON", "JSONCOMPACT", "YAML", "TOON", "RDF", "FLEXMI" })
    void anObjectOutsideTheTreeOfTheTopLevelObjectIsRejected(RepresentationFormat format) throws JsonProcessingException {
        String text = model(format);
        assertThrows(RuntimeException.class, () -> load(format, text));
    }

    @ParameterizedTest
    @EnumSource(names = { "XML", "JSON", "JSONCOMPACT", "YAML", "TOON" })
    void theErrorSaysThatTheObjectIsNotContained(RepresentationFormat format) throws JsonProcessingException {
        String text = model(format);
        RuntimeException e = assertThrows(RuntimeException.class, () -> load(format, text));
        StringBuilder messages = new StringBuilder();
        for (Throwable t = e; t != null; t = t.getCause()) messages.append(t.getMessage()).append('\n');
        assertTrue(messages.toString().contains("not contained in it"), messages.toString());
    }

}
