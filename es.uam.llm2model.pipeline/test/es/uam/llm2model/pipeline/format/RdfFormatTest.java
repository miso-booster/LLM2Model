package es.uam.llm2model.pipeline.format;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.io.IOException;
import java.util.stream.Stream;

import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.rdf4j.model.Model;
import org.eclipse.rdf4j.model.util.Values;
import org.eclipse.rdf4j.model.vocabulary.RDF;
import org.eclipse.rdf4j.rio.RDFFormat;
import org.eclipse.rdf4j.rio.Rio;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import es.uam.llm2model.pipeline.MetamodelPackages;
import es.uam.llm2model.pipeline.extractor.ExtractorFactory;
import es.uam.llm2model.pipeline.format.validator.FormatValidatorFactory;
import es.uam.llm2model.pipeline.formatter.FormatterFactory;
import es.uam.llm2model.pipeline.model.validator.ModelConformance;
import es.uam.llm2model.testutil.GenericModel;
import es.uam.llm2model.testutil.ModelWriters;
import es.uam.llm2model.testutil.TestMetamodels;

/** RDF (Turtle) is loaded strictly: types, multiplicities and containment are checked. */
class RdfFormatTest {

    private static final RepresentationFormat F = RepresentationFormat.RDF;

    private static final String OK = """
        @prefix map: <http://mindmap/0.1#> .
        @prefix : <http://example.org/model#> .
        :m a map:Map ; map:name "Plan" ; map:root :c1 .
        :c1 a map:Concept ; map:name "Modelling" ; map:subConcepts :c2, :c3 ; map:relatedTo :c3 .
        :c2 a map:Concept ; map:name "EMF" ; map:relatedTo :c1, :c3 .
        :c3 a map:Concept ; map:name "Xtext" .
        """;

    private static EObject load(String text, EPackage metamodel) {
        FormatValidatorFactory.from(F).create().validate(text, metamodel);
        return ExtractorFactory.from(F).create().extract(text, metamodel);
    }

    private static EPackage mindMap() {
        return TestMetamodels.load("MindMap");
    }

    /** Shortened from a real LLM output: apromore's nsURI is relative, and the prompt asks for the nsURI followed by '#'. */
    private static final String APROMORE = """
        @prefix mm: <apromore#> .
        @prefix : <http://example.org/model#> .

        :process1 a mm:CanonicalProcess ;
            mm:uri "urn:process:order" ;
            mm:version "1.0" ;
            mm:author "Analyst" ;
            mm:root :net2 ;
            mm:nets :net2 .

        :net2 a mm:Net ;
            mm:ident 1 ;
            mm:nodes :message3, :task4 ;
            mm:edges :edge5 .

        :message3 a mm:Message ;
            mm:ident 101 ;
            mm:name "StartMessage" ;
            mm:configurable false .

        :task4 a mm:Task ;
            mm:ident 102 ;
            mm:name "ReceiveOrder" ;
            mm:configurable false .

        :edge5 a mm:Edge ;
            mm:ident 201 ;
            mm:condition "received" ;
            mm:default false ;
            mm:source :message3 ;
            mm:target :task4 .
        """;

    @Test
    void acceptsTheNamespaceOfARelativeNsUriAsThePromptAsks() {
        EPackage metamodel = TestMetamodels.load("apromore");
        EObject model = load(APROMORE, metamodel);
        assertEquals(5, TestMetamodels.count(model));
        ModelConformance.checkModel(model);
    }

    @Test
    void acceptsTheNamespaceOfARelativeNsUriAsTheMetamodelShows() {
        EPackage metamodel = TestMetamodels.load("apromore");
        String text = APROMORE.replace("<apromore#>", "<" + RdfSupport.namespace(metamodel) + ">");
        assertTrue(text.contains("http://example.org/metamodel/apromore#"), text);
        assertEquals(5, TestMetamodels.count(load(text, metamodel)));
    }

    @Test
    void rejectsAnotherRelativeNamespace() {
        EPackage metamodel = TestMetamodels.load("apromore");
        String text = APROMORE.replace("<apromore#>", "<other#>");
        assertThrows(RuntimeException.class, () -> load(text, metamodel));
    }

    @Test
    void rejectsARelativeNamespaceForAnAbsoluteNsUri() {
        String text = OK.replace("<http://mindmap/0.1#>", "<MindMap#>");
        assertThrows(RuntimeException.class, () -> load(text, mindMap()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("es.uam.llm2model.testutil.TestMetamodels#names")
    void metamodelIsValidTurtleWithEveryClassAndFeature(String metamodelName) throws IOException {
        EPackage metamodel = TestMetamodels.load(metamodelName);
        Model model = Rio.parse(new StringReader(FormatterFactory.from(F).create().format(metamodel)), "", RDFFormat.TURTLE);
        long classes = MetamodelPackages.allClassifiers(metamodel).stream().filter(c -> c instanceof EClass).count();
        long features = MetamodelPackages.allClassifiers(metamodel).stream().filter(c -> c instanceof EClass)
            .mapToLong(c -> MetamodelPackages.features((EClass) c).size()).sum();
        assertEquals(classes, model.filter(null, RDF.TYPE, Values.iri("http://www.eclipse.org/emf/2002/Ecore#EClass")).size());
        assertEquals(features, model.filter(null, Values.iri("http://www.eclipse.org/emf/2002/Ecore#eStructuralFeatures"), null).size());
    }

    static Stream<Arguments> metamodelsAndStyles() {
        return TestMetamodels.namesWithoutUml().stream().flatMap(m -> Stream.of(Arguments.of(m, false), Arguments.of(m, true)));
    }

    @ParameterizedTest(name = "{0}, native literals and blank nodes={1}")
    @MethodSource("metamodelsAndStyles")
    void roundTripKeepsTheModel(String metamodelName, boolean nativeStyle) {
        EPackage metamodel = TestMetamodels.load(metamodelName);
        EObject original = GenericModel.build(metamodel);
        String text = ModelWriters.toTurtle(original, nativeStyle);
        assertTrue(EcoreUtil.equals(original, load(text, metamodel)), "extracted model differs from the original:\n" + text);
    }

    static Stream<Arguments> validVariants() {
        return Stream.of(
            Arguments.of("canonical", OK, 4),
            Arguments.of("nested blank nodes", "@prefix map: <http://mindmap/0.1#> .\n[] a map:Map ; map:root [ a map:Concept ; map:name \"A\" ; map:subConcepts [ a map:Concept ; map:name \"B\" ] ] .", 3),
            Arguments.of("consistent container reference", OK.replace(":c2 a map:Concept ;", ":c2 a map:Concept ; map:parent :c1 ;"), 4),
            Arguments.of("escaped quotes", OK.replace("\"EMF\"", "\"E \\\"M\\\" F, x\""), 4),
            Arguments.of("self cross-reference", OK.replace(":c3 a map:Concept ; map:name \"Xtext\" .", ":c3 a map:Concept ; map:name \"Xtext\" ; map:relatedTo :c3 ."), 4));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("validVariants")
    void acceptsValidVariants(String description, String text, int objects) {
        assertEquals(objects, TestMetamodels.count(load(text, mindMap())));
    }

    static Stream<Arguments> invalidVariants() {
        return Stream.of(
            Arguments.of("malformed Turtle", OK.replace(":c3 a map:Concept ; map:name \"Xtext\" .", ":c3 a map:Concept ; map:name \"Xtext\"")),
            Arguments.of("empty document", ""),
            Arguments.of("unknown class", OK.replace(":c3 a map:Concept", ":c3 a map:Idea")),
            Arguments.of("class in another namespace", OK.replace(":c3 a map:Concept", ":c3 a <http://other#Concept>")),
            Arguments.of("two types", OK.replace(":c3 a map:Concept", ":c3 a map:Concept, map:Map")),
            Arguments.of("unknown property", OK.replace("map:name \"EMF\"", "map:label \"EMF\"")),
            Arguments.of("property of another class", OK.replace("map:name \"Plan\"", "map:name \"Plan\" ; map:relatedTo :c1")),
            Arguments.of("IRI for an attribute", OK.replace("map:name \"EMF\"", "map:name :c1")),
            Arguments.of("literal for a reference", OK.replace("map:relatedTo :c3 .", "map:relatedTo \"c3\" .")),
            Arguments.of("two values of a single attribute", OK.replace("map:name \"EMF\"", "map:name \"EMF\", \"EMF2\"")),
            Arguments.of("two values of a single containment", OK.replace("map:root :c1 .", "map:root :c1, :c3 .")),
            Arguments.of("dangling reference", OK.replace("map:relatedTo :c1, :c3", "map:relatedTo :c1, :c9")),
            Arguments.of("untyped subject", OK + ":c4 map:name \"x\" .\n"),
            Arguments.of("contained twice", OK.replace(":c2 a map:Concept ; map:name \"EMF\" ;", ":c2 a map:Concept ; map:name \"EMF\" ; map:subConcepts :c3 ;")),
            Arguments.of("two roots", OK + ":c4 a map:Concept .\n"),
            Arguments.of("containment cycle", "@prefix map: <http://mindmap/0.1#> .\n@prefix : <http://example.org/model#> .\n:a a map:Concept ; map:subConcepts :b .\n:b a map:Concept ; map:subConcepts :a ."),
            Arguments.of("self containment", OK.replace(":c3 a map:Concept ; map:name \"Xtext\" .", ":c3 a map:Concept ; map:name \"Xtext\" ; map:subConcepts :c3 .")),
            Arguments.of("wrong target type", OK.replace("map:relatedTo :c3 .", "map:relatedTo :m .")),
            Arguments.of("inconsistent container reference", OK.replace(":c2 a map:Concept ;", ":c2 a map:Concept ; map:parent :c3 ;")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidVariants")
    void rejectsInvalidModels(String description, String text) {
        assertThrows(RuntimeException.class, () -> load(text, mindMap()));
    }

    @Test
    void checksLiteralTypesAndAbstractClasses() {
        EPackage sm = TestMetamodels.load("StateMachines");
        EClass state = (EClass) sm.getEClassifier("State");
        EAttribute isFinal = (EAttribute) state.getEStructuralFeature("isFinal");
        String root = sm.getEClassifiers().stream()
            .filter(c -> c instanceof EClass k && !k.isAbstract() && k.getEAllContainments().stream().anyMatch(r -> r.getEReferenceType().isSuperTypeOf(state)))
            .map(EClassifier::getName).findFirst().orElseThrow();
        String containment = ((EClass) sm.getEClassifier(root)).getEAllContainments().stream()
            .filter(r -> r.getEReferenceType().isSuperTypeOf(state)).findFirst().orElseThrow().getName();
        String ok = "@prefix s: <" + RdfSupport.namespace(sm) + "> .\n@prefix : <http://example.org/model#> .\n"
            + ":r a s:" + root + " ; s:" + containment + " :s1 .\n:s1 a s:State ; s:" + isFinal.getName() + " true .";

        assertEquals(2, TestMetamodels.count(load(ok, sm)));
        assertThrows(RuntimeException.class, () -> load(ok.replace(" true .", " \"maybe\" ."), sm));
        sm.getEClassifiers().stream().filter(c -> c instanceof EClass k && k.isAbstract()).findFirst()
            .ifPresent(a -> assertThrows(RuntimeException.class, () -> load(ok.replace(":s1 a s:State", ":s1 a s:" + a.getName()), sm)));
    }

    // ==========================
    // Prompt examples
    // ==========================

    @Test
    void promptMetamodelExampleIsTheFormatterOutput() {
        String prompt = F.getMetamodelRules().stripIndent();
        String example = prompt.substring(prompt.lastIndexOf("@prefix rdf:"));
        assertEquals(FormatterFactory.from(F).create().format(TestMetamodels.library()).strip(), example.strip());
    }

    @Test
    void promptModelExampleLoadsAgainstLibrary() {
        String prompt = F.getModelRules().stripIndent();
        String example = prompt.substring(prompt.lastIndexOf("@prefix lib:"));
        assertEquals(5, TestMetamodels.count(load(example, TestMetamodels.library())));
    }
}
