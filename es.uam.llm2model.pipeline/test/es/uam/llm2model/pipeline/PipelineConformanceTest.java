package es.uam.llm2model.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

import es.uam.llm.LLMClient;
import es.uam.llm.LLMProvider;
import es.uam.llm.LLMResponse;
import es.uam.llm2model.experiment.ExperimentTracker;
import es.uam.llm2model.experiment.RunRecord;
import es.uam.llm2model.pipeline.format.RdfSupport;
import es.uam.llm2model.pipeline.format.RepresentationFormat;
import es.uam.llm2model.pipeline.format.ToonSupport;
import es.uam.llm2model.testutil.TestMetamodels;

/** The pipeline gives the same verdict in every output format. */
class PipelineConformanceTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final EPackage METAMODEL = TestMetamodels.load("cpntools");

    private static final String JSON_MODEL = """
        {"instances":[{"id":"n1","type":"Cpnet","references":{
          "binder":{"id":"b2","type":"Binder","references":{"pages":[{"id":"p3","type":"Page","references":{
            "places":[{"id":"l4","type":"Place","references":{"type":"i7"}}],
            "arcs":[{"id":"a5","type":"Arc","references":{%s}}],
            "transs":[{"id":"t6","type":"Trans"}]}}]}},
          "globbox":{"id":"g8","type":"Globbox","references":{"declarations":[{"id":"i7","type":"Integer"}]}}}}]}
        """;

    private static final String XMI_MODEL = """
        <?xml version="1.0" encoding="UTF-8"?>
        <cpntools:Cpnet xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xmlns:cpntools="http://io.github.abelgomez/cpntools/1.0" xmi:id="n1">
          <binder xmi:id="b2"><pages xmi:id="p3">
            <places xmi:id="l4" type="i7"/>
            <arcs xmi:id="a5" %s/>
            <transs xmi:id="t6"/>
          </pages></binder>
          <globbox xmi:id="g8"><declarations xsi:type="cpntools:Integer" xmi:id="i7"/></globbox>
        </cpntools:Cpnet>
        """;

    private static final String FLEXMI_MODEL = """
        <?nsuri http://io.github.abelgomez/cpntools/1.0?>
        <Cpnet _id="n1">
          <Binder _id="b2">
            <Page _id="p3">
              <Place _id="l4" type="i7"/>
              <Arc _id="a5" %s/>
              <Trans _id="t6"/>
            </Page>
          </Binder>
          <Globbox _id="g8">
            <Integer _id="i7"/>
          </Globbox>
        </Cpnet>
        """;

    private static final String RDF_MODEL = """
        @prefix : <http://example.org/model#> .
        :n1 a mm:Cpnet ; mm:binder :b2 ; mm:globbox :g8 .
        :b2 a mm:Binder ; mm:pages :p3 .
        :p3 a mm:Page ; mm:places :l4 ; mm:arcs :a5 ; mm:transs :t6 .
        :l4 a mm:Place ; mm:type :i7 .
        :a5 a mm:Arc %s .
        :t6 a mm:Trans .
        :g8 a mm:Globbox ; mm:declarations :i7 .
        :i7 a mm:Integer .
        """;

    private static final String JAVA_MODEL = """
        import java.util.List;
        import org.eclipse.emf.common.util.URI;
        import org.eclipse.emf.ecore.EClass;
        import org.eclipse.emf.ecore.EObject;
        import org.eclipse.emf.ecore.EPackage;
        import org.eclipse.emf.ecore.resource.Resource;
        import org.eclipse.emf.ecore.util.EcoreUtil;
        import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;

        public class ModelGen {
            private static EObject make(EPackage m, String c) {
                return EcoreUtil.create((EClass) m.getEClassifier(c));
            }
            private static void set(EObject o, String f, Object v) {
                o.eSet(o.eClass().getEStructuralFeature(f), v);
            }
            @SuppressWarnings("unchecked")
            private static void add(EObject o, String f, EObject v) {
                ((List<EObject>) o.eGet(o.eClass().getEStructuralFeature(f))).add(v);
            }
            public static Resource genModel(EPackage metamodel) {
                EObject n = make(metamodel, "Cpnet"), b = make(metamodel, "Binder"), pg = make(metamodel, "Page"),
                    l = make(metamodel, "Place"), a = make(metamodel, "Arc"), t = make(metamodel, "Trans"),
                    g = make(metamodel, "Globbox"), i = make(metamodel, "Integer");
                set(n, "binder", b); set(n, "globbox", g);
                add(b, "pages", pg);
                add(pg, "places", l); add(pg, "arcs", a); add(pg, "transs", t);
                add(g, "declarations", i);
                set(l, "type", i);
                %s
                Resource r = new XMIResourceImpl(URI.createURI("model.xmi"));
                r.getContents().add(n);
                return r;
            }
        }
        """;

    /** The model in the given format, with or without the required references of the Arc. */
    private static String model(RepresentationFormat format, boolean required) throws JsonProcessingException {
        String json = JSON_MODEL.formatted(required ? "\"place\":\"l4\",\"trans\":\"t6\"" : "");
        JsonNode tree = JSON.readTree(json);
        return switch (format) {
            case XML -> XMI_MODEL.formatted(required ? "place=\"l4\" trans=\"t6\"" : "");
            case JSON -> json;
            case JSONCOMPACT -> JSON.writeValueAsString(tree);
            case YAML -> new ObjectMapper(new YAMLFactory()).writeValueAsString(tree);
            case TOON -> ToonSupport.fromJson(JSON.writeValueAsString(tree));
            case FLEXMI -> FLEXMI_MODEL.formatted(required ? "place=\"l4\" trans=\"t6\"" : "");
            case RDF -> "@prefix mm: <" + RdfSupport.namespace(METAMODEL) + "> .\n"
                    + RDF_MODEL.formatted(required ? "; mm:place :l4 ; mm:trans :t6" : "");
            case JAVA -> JAVA_MODEL.formatted(required ? "set(a, \"place\", l); set(a, \"trans\", t);" : "");
            default -> throw new IllegalArgumentException(format.name());
        };
    }

    /** A pipeline whose LLM answers the given text. */
    private static Pipeline pipeline(RepresentationFormat format, String response, ExperimentTracker tracker) {
        return new Pipeline(RepresentationFormat.XML, format, LLMProvider.OPENAI, tracker) {
            @Override
            protected LLMClient createClient(String modelName, Double temperature) {
                return new LLMClient(null) {
                    @Override
                    public LLMResponse generateResponse(String prompt) {
                        return new LLMResponse(response, null, null, null);
                    }
                };
            }
        };
    }

    /** The result of the pipeline when the LLM answers the given text. */
    private static RunRecord process(RepresentationFormat format, String response, boolean[] extracted) {
        ExperimentTracker tracker = new ExperimentTracker();
        EObject model = pipeline(format, response, tracker).execute(METAMODEL, "task", "model", 0.0, "id");
        extracted[0] = model != null;
        return tracker.getRuns().getLast();
    }

    @ParameterizedTest
    @EnumSource(names = { "XML", "JSON", "JSONCOMPACT", "YAML", "TOON", "FLEXMI", "RDF", "JAVA" })
    void aModelWithItsRequiredReferencesIsValid(RepresentationFormat format) throws JsonProcessingException {
        boolean[] extracted = new boolean[1];
        RunRecord run = process(format, model(format, true), extracted);
        assertNull(run.getErrorMessage());
        assertTrue(run.isFormatValid());
        assertTrue(extracted[0]);
    }

    @ParameterizedTest
    @EnumSource(names = { "XML", "JSON", "JSONCOMPACT", "YAML", "TOON", "FLEXMI", "RDF", "JAVA" })
    void aModelWithoutItsRequiredReferencesIsNotValid(RepresentationFormat format) throws JsonProcessingException {
        boolean[] extracted = new boolean[1];
        RunRecord run = process(format, model(format, false), extracted);
        assertFalse(run.isFormatValid());
        assertFalse(extracted[0]);
        assertNotNull(run.getErrorMessage());
        assertTrue(run.getErrorMessage().contains("must be set"), run.getErrorMessage());
        assertEquals(false, run.isMeetsSpecification());
    }

    /** The prompt only asks for an in-memory Resource: no URI may depend on a factory being registered. */
    @ParameterizedTest
    @ValueSource(strings = { "model.uml", "memory:/model.uml", "http://example.org/model", "model", "model.xmi" })
    void aJavaGeneratorMayCreateItsResourceWithAnyUri(String uri) throws JsonProcessingException {
        String source = model(RepresentationFormat.JAVA, true).replace(
                "new XMIResourceImpl(URI.createURI(\"model.xmi\"))",
                "new org.eclipse.emf.ecore.resource.impl.ResourceSetImpl().createResource(URI.createURI(\"" + uri + "\"))");
        assertTrue(source.contains("createResource"));

        boolean[] extracted = new boolean[1];
        RunRecord run = process(RepresentationFormat.JAVA, source, extracted);
        assertNull(run.getErrorMessage());
        assertTrue(run.isFormatValid());
        assertTrue(extracted[0]);
    }

    /** The result of completing a call of the given pipeline with the given saver. */
    private static EObject complete(Pipeline pipeline, Consumer<EObject> saver) {
        return pipeline.complete(METAMODEL, Pipeline.call(pipeline.prepare(METAMODEL, "task", "model", 0.0, "id")), saver);
    }

    @Test
    void aValidModelIsSavedBeforeTheRunIsRecorded() throws JsonProcessingException {
        ExperimentTracker tracker = new ExperimentTracker();
        List<EObject> saved = new ArrayList<>();

        EObject model = complete(pipeline(RepresentationFormat.JSON, model(RepresentationFormat.JSON, true), tracker), saved::add);

        assertNotNull(model);
        assertEquals(List.of(model), saved);
        assertTrue(tracker.getRuns().getLast().isFormatValid());
    }

    @Test
    void aModelThatCannotBeSavedIsAnInvalidRun() throws JsonProcessingException {
        ExperimentTracker tracker = new ExperimentTracker();

        EObject model = complete(pipeline(RepresentationFormat.JSON, model(RepresentationFormat.JSON, true), tracker),
                m -> { throw new RuntimeException("Error saving model to: model.xmi"); });

        assertNull(model);
        RunRecord run = tracker.getRuns().getLast();
        assertEquals(1, tracker.getRuns().size());
        assertFalse(run.isFormatValid());
        assertFalse(run.isMeetsSpecification());
        assertTrue(run.getErrorMessage().contains("Error saving model"), run.getErrorMessage());
        assertNotNull(run.getResponse());
    }

    @Test
    void anInvalidModelIsNotSaved() throws JsonProcessingException {
        List<EObject> saved = new ArrayList<>();

        assertNull(complete(pipeline(RepresentationFormat.JSON, model(RepresentationFormat.JSON, false), new ExperimentTracker()), saved::add));
        assertTrue(saved.isEmpty());
    }

    @Test
    void aFailedLlmCallIsRecordedAsAFailedRun() {
        ExperimentTracker tracker = new ExperimentTracker();
        Pipeline pipeline = new Pipeline(RepresentationFormat.XML, RepresentationFormat.XML, LLMProvider.OPENAI, tracker) {
            @Override
            protected LLMClient createClient(String modelName, Double temperature) {
                return new LLMClient(null) {
                    @Override
                    public LLMResponse generateResponse(String prompt) {
                        throw new RuntimeException("request timed out");
                    }
                };
            }
        };

        assertNull(pipeline.execute(METAMODEL, "task", "model", 0.0, "id"));

        RunRecord run = tracker.getRuns().getLast();
        assertEquals("id", run.getId());
        assertNotNull(run.getPrompt());
        assertNull(run.getResponse());
        assertFalse(run.isFormatValid());
        assertFalse(run.isMeetsSpecification());
        assertEquals("request timed out", run.getErrorMessage());
        assertTrue(run.getErrorDetails().contains("request timed out"));
        assertNull(run.getTotalTokens());
    }
}
