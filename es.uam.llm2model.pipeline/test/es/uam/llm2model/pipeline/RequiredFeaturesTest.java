package es.uam.llm2model.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import es.uam.llm2model.persistence.MetamodelPersistence;
import es.uam.llm2model.pipeline.extractor.ExtractorFactory;
import es.uam.llm2model.pipeline.format.RdfSupport;
import es.uam.llm2model.pipeline.format.RepresentationFormat;
import es.uam.llm2model.pipeline.format.ToonSupport;
import es.uam.llm2model.pipeline.format.validator.FormatValidatorFactory;
import es.uam.llm2model.pipeline.formatter.FormatterFactory;
import es.uam.llm2model.pipeline.model.validator.ModelConformance;
import es.uam.llm2model.pipeline.model.validator.ReferenceCheck;
import es.uam.llm2model.pipeline.model.validator.rules.InstanceCountRule;
import es.uam.llm2model.pipeline.model.validator.rules.ReferenceCountRule;
import es.uam.llm2model.testutil.TestMetamodels;

/** A model only has to set the required features it can set. */
class RequiredFeaturesTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final EPackage ECORE = TestMetamodels.load("ecore");

    private static final String JSON_MODEL = """
        {"instances":[{"id":"p1","type":"EPackage","attributes":{"name":"p"},"references":{
          "eClassifiers":[
            {"id":"c2","type":"EClass","attributes":{"name":"C"},"references":{"eStructuralFeatures":[
              {"id":"a3","type":"EAttribute","attributes":{"name":"a"},"references":{"eType":"d5"}},
              {"id":"r4","type":"EReference","attributes":{"name":"r"},"references":{"eType":"c2"}}]}},
            {"id":"d5","type":"EDataType","attributes":{"name":"D"}}],
          "eAnnotations":[{"id":"n6","type":"EAnnotation","attributes":{"source":"s"},"references":{
            "references":["c2"],
            "contents":[{"id":"o7","type":"EObject"}]}}]}}]}
        """;

    private static final String XMI_MODEL = """
        <?xml version="1.0" encoding="UTF-8"?>
        <ecore:EPackage xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xmlns:ecore="http://www.eclipse.org/emf/2002/Ecore" xmi:id="p1" name="p">
          <eAnnotations xmi:id="n6" source="s" references="c2"><contents xsi:type="ecore:EObject" xmi:id="o7"/></eAnnotations>
          <eClassifiers xsi:type="ecore:EClass" xmi:id="c2" name="C">
            <eStructuralFeatures xsi:type="ecore:EAttribute" xmi:id="a3" name="a" eType="d5"/>
            <eStructuralFeatures xsi:type="ecore:EReference" xmi:id="r4" name="r" eType="c2"/>
          </eClassifiers>
          <eClassifiers xsi:type="ecore:EDataType" xmi:id="d5" name="D"/>
        </ecore:EPackage>
        """;

    private static final String FLEXMI_MODEL = """
        <?nsuri http://www.eclipse.org/emf/2002/Ecore?>
        <EPackage _id="p1" name="p">
          <eAnnotations _id="n6" source="s" references="c2"><contents _id="o7"/></eAnnotations>
          <EClass _id="c2" name="C">
            <EAttribute _id="a3" name="a" eType="d5"/>
            <EReference _id="r4" name="r" eType="c2"/>
          </EClass>
          <EDataType _id="d5" name="D"/>
        </EPackage>
        """;

    private static final String RDF_MODEL = """
        @prefix : <http://example.org/model#> .
        :p1 a mm:EPackage ; mm:name "p" ; mm:eClassifiers :c2, :d5 ; mm:eAnnotations :n6 .
        :c2 a mm:EClass ; mm:name "C" ; mm:eStructuralFeatures :a3, :r4 .
        :a3 a mm:EAttribute ; mm:name "a" ; mm:eType :d5 .
        :r4 a mm:EReference ; mm:name "r" ; mm:eType :c2 .
        :d5 a mm:EDataType ; mm:name "D" .
        :n6 a mm:EAnnotation ; mm:source "s" ; mm:references :c2 ; mm:contents :o7 .
        :o7 a mm:EObject .
        """;

    private static final String JAVA_MODEL = """
        import java.util.List;
        import org.eclipse.emf.common.util.URI;
        import org.eclipse.emf.ecore.EClass;
        import org.eclipse.emf.ecore.EObject;
        import org.eclipse.emf.ecore.EPackage;
        import org.eclipse.emf.ecore.resource.Resource;
        import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;

        public class ModelGen {
            private static EObject make(EPackage m, String c) {
                return m.getEFactoryInstance().create((EClass) m.getEClassifier(c));
            }
            private static void set(EObject o, String f, Object v) {
                o.eSet(o.eClass().getEStructuralFeature(f), v);
            }
            @SuppressWarnings("unchecked")
            private static void add(EObject o, String f, EObject v) {
                ((List<EObject>) o.eGet(o.eClass().getEStructuralFeature(f))).add(v);
            }
            public static Resource genModel(EPackage metamodel) {
                EObject p = make(metamodel, "EPackage"), c = make(metamodel, "EClass"), a = make(metamodel, "EAttribute"),
                    r = make(metamodel, "EReference"), d = make(metamodel, "EDataType"), n = make(metamodel, "EAnnotation"),
                    o = make(metamodel, "EObject");
                set(p, "name", "p"); set(c, "name", "C"); set(a, "name", "a"); set(r, "name", "r"); set(d, "name", "D");
                add(p, "eClassifiers", c); add(p, "eClassifiers", d); add(p, "eAnnotations", n);
                add(c, "eStructuralFeatures", a); add(c, "eStructuralFeatures", r);
                set(a, "eType", d); set(r, "eType", c);
                add(n, "references", c); add(n, "contents", o);
                Resource resource = new XMIResourceImpl(URI.createURI("model.xmi"));
                resource.getContents().add(p);
                return resource;
            }
        }
        """;

    private static String model(RepresentationFormat format) throws JsonProcessingException {
        JsonNode tree = JSON.readTree(JSON_MODEL);
        return switch (format) {
            case XML -> XMI_MODEL;
            case JSON -> JSON_MODEL;
            case JSONCOMPACT -> JSON.writeValueAsString(tree);
            case YAML -> new ObjectMapper(new YAMLFactory()).writeValueAsString(tree);
            case TOON -> ToonSupport.fromJson(JSON.writeValueAsString(tree));
            case FLEXMI -> FLEXMI_MODEL;
            case RDF -> "@prefix mm: <" + RdfSupport.namespace(ECORE) + "> .\n" + RDF_MODEL;
            case JAVA -> JAVA_MODEL;
            default -> throw new IllegalArgumentException(format.name());
        };
    }

    private static EObject load(RepresentationFormat format, String text, EPackage metamodel) {
        FormatValidatorFactory.from(format).create().validate(text, metamodel);
        EObject model = ExtractorFactory.from(format).create().extract(text, metamodel);
        ReferenceCheck.checkReferencesInModel(model);
        ModelConformance.checkModel(model);
        return model;
    }

    @ParameterizedTest
    @EnumSource(names = { "XML", "JSON", "JSONCOMPACT", "YAML", "TOON", "FLEXMI", "RDF", "JAVA" })
    void anEcoreModelOnlyHasToSetWhatItCanSet(RepresentationFormat format) throws JsonProcessingException {
        EObject model = load(format, model(format), ECORE);
        assertTrue(new InstanceCountRule(7).validate(model).isSuccess());
        assertTrue(new ReferenceCountRule(3).validate(model).isSuccess());
    }

    @Test
    void mustBeSetLeavesOutWhatAModelCannotOrDoesNotHaveToSet() {
        EPackage ecore = ECORE;
        var ePackage = (org.eclipse.emf.ecore.EClass) ecore.getEClassifier("EPackage");
        var eReference = (org.eclipse.emf.ecore.EClass) ecore.getEClassifier("EReference");
        org.junit.jupiter.api.Assertions.assertFalse(MetamodelPackages.mustBeSet(ePackage.getEStructuralFeature("eFactoryInstance")));
        org.junit.jupiter.api.Assertions.assertFalse(MetamodelPackages.mustBeSet(eReference.getEStructuralFeature("eReferenceType")));
        var net = (org.eclipse.emf.ecore.EClass) TestMetamodels.load("apromore").getEClassifier("Net");
        assertTrue(MetamodelPackages.mustBeSet(net.getEStructuralFeature("nodes")));
    }

    private static org.eclipse.emf.ecore.EClass eClass(EPackage metamodel, String name) {
        return (org.eclipse.emf.ecore.EClass) metamodel.getEClassifier(name);
    }

    /** Asked for an eFactoryInstance, an LLM writes an EFactory that nothing can contain, so it does not see it. */
    @ParameterizedTest
    @EnumSource(names = { "XML", "JSON", "JSONCOMPACT", "YAML", "TOON", "FLEXMI", "RDF" })
    void theLlmDoesNotSeeTheTransientFeatures(RepresentationFormat format) {
        EPackage ecore = MetamodelPersistence.loadEcore("metamodels/ecore.ecore");
        String shown = FormatterFactory.from(format).create().format(MetamodelPackages.withoutTransientFeatures(ecore));
        assertFalse(shown.contains("eFactoryInstance"), shown);
        assertFalse(shown.contains("EFactory"), shown);
        assertTrue(shown.contains("eClassifiers"), shown);
    }

    @Test
    void hidingTransientFeaturesKeepsTheRestOfTheMetamodelAndLeavesTheOriginalAlone() {
        EPackage ecore = MetamodelPersistence.loadEcore("metamodels/ecore.ecore");
        EPackage view = MetamodelPackages.withoutTransientFeatures(ecore);

        assertNull(eClass(view, "EPackage").getEStructuralFeature("eFactoryInstance"));
        assertNull(view.getEClassifier("EFactory"));
        assertNull(eClass(view, "EAnnotation").getEStructuralFeature("eModelElement"));
        // the opposite end stays without an opposite
        var eAnnotations = (org.eclipse.emf.ecore.EReference) eClass(view, "EModelElement").getEStructuralFeature("eAnnotations");
        assertTrue(eAnnotations.isContainment());
        assertNull(eAnnotations.getEOpposite());
        // the features of the view point to its own classes
        assertSame(eClass(view, "EClassifier"), ((org.eclipse.emf.ecore.EReference) eClass(view, "EPackage")
                .getEStructuralFeature("eClassifiers")).getEReferenceType());

        assertNotNull(eClass(ecore, "EPackage").getEStructuralFeature("eFactoryInstance"));
        assertNotNull(ecore.getEClassifier("EFactory"));
        assertNotNull(((org.eclipse.emf.ecore.EReference) eClass(ecore, "EModelElement")
                .getEStructuralFeature("eAnnotations")).getEOpposite());
    }

    @ParameterizedTest
    @ValueSource(strings = { "BPMN20", "223_005_096_sqlmodel--1175788558" })
    void noTransientFeatureIsLeftInTheOtherMetamodelsThatDeclareThem(String name) {
        EPackage metamodel = TestMetamodels.load(name);
        EPackage view = MetamodelPackages.withoutTransientFeatures(metamodel);
        assertNotSame(metamodel, view);
        assertEquals(MetamodelPackages.allClassifiers(metamodel).size(), MetamodelPackages.allClassifiers(view).size());
        for (var classifier : MetamodelPackages.allClassifiers(view)) {
            if (classifier instanceof org.eclipse.emf.ecore.EClass c) {
                c.getEStructuralFeatures().forEach(f -> assertFalse(f.isTransient() && MetamodelPackages.isSettable(f), f.getName()));
            }
        }
    }

    /** Root contains children whose transient container reference points back to it. */
    private static EPackage rootWithTransientContainer() {
        var factory = org.eclipse.emf.ecore.EcoreFactory.eINSTANCE;
        EPackage metamodel = factory.createEPackage();
        metamodel.setName("m");
        var root = factory.createEClass();
        root.setName("Root");
        var child = factory.createEClass();
        child.setName("Child");
        metamodel.getEClassifiers().add(root);
        metamodel.getEClassifiers().add(child);
        var children = factory.createEReference();
        children.setName("children");
        children.setEType(child);
        children.setContainment(true);
        children.setUpperBound(-1);
        var parent = factory.createEReference();
        parent.setName("parent");
        parent.setEType(root);
        parent.setTransient(true);
        children.setEOpposite(parent);
        parent.setEOpposite(children);
        root.getEStructuralFeatures().add(children);
        child.getEStructuralFeatures().add(parent);
        return metamodel;
    }

    @Test
    void aRootClassIsNotHiddenWithTheContainerReferenceOfItsChildren() {
        EPackage view = MetamodelPackages.withoutTransientFeatures(rootWithTransientContainer());
        assertNotNull(view.getEClassifier("Root"));
        assertNull(eClass(view, "Child").getEStructuralFeature("parent"));
    }

    @Test
    void aMetamodelWithoutTransientFeaturesIsShownAsItIs() {
        EPackage metamodel = TestMetamodels.load("cpntools");
        assertSame(metamodel, MetamodelPackages.withoutTransientFeatures(metamodel));
    }

    /** What the LLM is shown and what the model is validated against are not the same metamodel. */
    @Test
    void thePromptHidesTheFactoriesButTheModelIsValidatedAgainstTheWholeMetamodel() {
        EPackage ecore = MetamodelPersistence.loadEcore("metamodels/ecore.ecore");
        ExperimentTracker tracker = new ExperimentTracker();
        Pipeline pipeline = new Pipeline(RepresentationFormat.JSON, RepresentationFormat.JSON, LLMProvider.OPENAI, tracker) {
            @Override
            protected LLMClient createClient(String modelName, Double temperature) {
                return new LLMClient(null) {
                    @Override
                    public LLMResponse generateResponse(String prompt) {
                        return new LLMResponse(JSON_MODEL, null, null, null);
                    }
                };
            }
        };
        assertNotNull(pipeline.execute(ecore, "task", "model", 0.0, "id"));
        assertFalse(tracker.getRuns().getLast().getPrompt().contains("eFactoryInstance"));
        assertNotNull(eClass(ecore, "EPackage").getEStructuralFeature("eFactoryInstance"));
    }

    @Test
    void theXmlPromptAsksForTheIdAndAPathIsStillRejected() {
        assertTrue(RepresentationFormat.XML.getModelRules().contains("never a path such as \"#//item7\""));
        String text = XMI_MODEL.replace("eType=\"c2\"", "eType=\"#//c2\"");
        assertThrows(RuntimeException.class, () -> load(RepresentationFormat.XML, text, ECORE));
    }
}
