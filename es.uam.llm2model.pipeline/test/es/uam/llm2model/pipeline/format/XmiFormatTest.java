package es.uam.llm2model.pipeline.format;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.eclipse.emf.common.util.Diagnostic;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.util.Diagnostician;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import es.uam.llm2model.pipeline.extractor.ExtractorFactory;
import es.uam.llm2model.pipeline.format.validator.FormatValidatorFactory;
import es.uam.llm2model.pipeline.model.validator.rules.ReferenceCountRule;
import es.uam.llm2model.testutil.GenericModel;
import es.uam.llm2model.testutil.ModelWriters;
import es.uam.llm2model.testutil.TestMetamodels;

class XmiFormatTest {

    private static final RepresentationFormat F = RepresentationFormat.XML;

    private static EObject load(String text, EPackage metamodel) {
        FormatValidatorFactory.from(F).create().validate(text, metamodel);
        return ExtractorFactory.from(F).create().extract(text, metamodel);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("es.uam.llm2model.testutil.TestMetamodels#namesWithoutUml")
    void roundTripKeepsTheModel(String metamodelName) {
        EPackage metamodel = TestMetamodels.load(metamodelName);
        EObject original = GenericModel.build(metamodel);
        String text = ModelWriters.toXmi(EcoreUtil.copy(original));
        // The generic model cannot always set the required cross references, so the EMF validation
        // is only checked when the generated model satisfies the metamodel.
        boolean validModel = Diagnostician.INSTANCE.validate(original).getSeverity() == Diagnostic.OK;
        EObject extracted = validModel ? load(text, metamodel) : ExtractorFactory.from(F).create().extract(text, metamodel);
        assertTrue(EcoreUtil.equals(original, extracted), "extracted model differs from the original:\n" + text);
    }

    /** The task asks for a numbered identifier on every instance: in XMI, an xmi:id. */
    @Test
    void acceptsNumberedXmiIdsOnEveryObject() {
        EPackage metamodel = TestMetamodels.load("MindMap");
        String text = """
            <?xml version="1.0" encoding="UTF-8"?>
            <map:Map xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI" xmlns:map="http://mindmap/0.1" xmi:id="map1" name="Plan">
              <root xmi:id="concept2" name="A" relatedTo="concept4">
                <subConcepts xmi:id="concept3" name="B" relatedTo="concept2 concept4"/>
                <subConcepts xmi:id="concept4" name="C"/>
              </root>
            </map:Map>
            """;
        EObject model = load(text, metamodel);
        assertEquals(4, TestMetamodels.count(model));
        EObject root = (EObject) model.eGet(model.eClass().getEStructuralFeature("root"));
        Object c = ((List<?>) root.eGet(root.eClass().getEStructuralFeature("subConcepts"))).get(1);
        assertEquals(List.of(c), root.eGet(root.eClass().getEStructuralFeature("relatedTo")));
    }

    /** UML's extended metadata renames Activity.ownedNode and makes Comment.body an element: features keep their names. */
    @Test
    void ignoresTheExtendedMetadataOfTheMetamodel() {
        EPackage uml = TestMetamodels.load("UML");
        String text = """
            <uml:Model xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI" xmlns:uml="http://www.eclipse.org/uml2/5.0.0/UML" xmi:id="m1" name="M">
              <packagedElement xmi:type="uml:Activity" xmi:id="a2" name="A">
                <ownedComment xmi:id="c3" body="note" annotatedElement="a2"/>
                <ownedNode xmi:type="uml:InitialNode" xmi:id="i4" name="start"/>
              </packagedElement>
            </uml:Model>
            """;
        EObject model = load(text, uml);
        assertEquals(4, TestMetamodels.count(model));
        EObject comment = first(model, "Comment");
        assertEquals("note", comment.eGet(comment.eClass().getEStructuralFeature("body")));
        EObject activity = first(model, "Activity");
        assertEquals(List.of(first(model, "InitialNode")), activity.eGet(activity.eClass().getEStructuralFeature("ownedNode")));
    }

    private static String cpntoolsModel(String fusionAttributes, String arcAttributes) {
        return """
            <?xml version="1.0" encoding="UTF-8"?>
            <cpntools:Cpnet xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xmlns:cpntools="http://io.github.abelgomez/cpntools/1.0" xmi:id="cpnet1">
              <fusions xmi:id="fusion2" name="F" %s/>
              <binder xmi:id="binder3">
                <pages xmi:id="page4" name="P">
                  <places xmi:id="place5" text="P1" type="integer9" fusion="fusion2"/>
                  <arcs xmi:id="arc6" %s/>
                  <transs xmi:id="trans7" text="T1"/>
                </pages>
              </binder>
              <globbox xmi:id="globbox8">
                <declarations xsi:type="cpntools:Integer" xmi:id="integer9" idname="INT"/>
              </globbox>
            </cpntools:Cpnet>
            """.formatted(fusionAttributes, arcAttributes);
    }

    private static EObject first(EObject model, String className) {
        for (var objects = model.eAllContents(); objects.hasNext();) {
            EObject object = objects.next();
            if (object.eClass().getName().equals(className)) return object;
        }
        throw new AssertionError("No object of class " + className);
    }

    /** cpntools' Arc.place, Arc.trans and Place.fusion are single-valued and their opposites are many. */
    @Test
    void keepsSingleValuedReferencesWhoseOppositeIsMany() {
        EPackage metamodel = TestMetamodels.load("cpntools");
        EObject model = load(cpntoolsModel("", "place=\"place5\" trans=\"trans7\""), metamodel);
        EObject place = first(model, "Place");
        EObject arc = first(model, "Arc");
        assertEquals(place, arc.eGet(arc.eClass().getEStructuralFeature("place")));
        assertEquals(first(model, "Trans"), arc.eGet(arc.eClass().getEStructuralFeature("trans")));
        assertEquals(first(model, "Fusion"), place.eGet(place.eClass().getEStructuralFeature("fusion")));
        assertEquals(List.of(arc), place.eGet(place.eClass().getEStructuralFeature("arcs")));
        assertTrue(new ReferenceCountRule(4).validate(model).isSuccess());
    }

    @Test
    void aLinkWrittenAtBothEndsIsKeptOnce() {
        EPackage metamodel = TestMetamodels.load("cpntools");
        EObject model = load(cpntoolsModel("places=\"place5\"", "place=\"place5\" trans=\"trans7\""), metamodel);
        EObject fusion = first(model, "Fusion");
        assertEquals(List.of(first(model, "Place")), fusion.eGet(fusion.eClass().getEStructuralFeature("places")));
        assertTrue(new ReferenceCountRule(4).validate(model).isSuccess());
    }

    @Test
    void rejectsMalformedXml() {
        EPackage metamodel = TestMetamodels.load("MindMap");
        String text = ModelWriters.toXmi(GenericModel.build(metamodel));
        String broken = text.substring(0, text.lastIndexOf('<'));
        assertThrows(RuntimeException.class, () -> load(broken, metamodel));
    }

    private static String ecoreModel(String annotation, String eClass) {
        return """
            <ecore:EPackage xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xmlns:ecore="http://www.eclipse.org/emf/2002/Ecore" xmi:id="p1" name="p">
              <eAnnotations xmi:id="n2" source="s" %s
              <eClassifiers xsi:type="ecore:EClass" xmi:id="c3" name="C">%s</eClassifiers>
            </ecore:EPackage>
            """.formatted(annotation, eClass);
    }

    private static String rootMessage(Runnable action) {
        Throwable t = assertThrows(RuntimeException.class, action::run);
        while (t.getCause() != null) t = t.getCause();
        return t.getMessage();
    }

    /** EMF would not link the target: it creates a new object outside the tree, or stops at an unrelated error. */
    @ParameterizedTest
    @ValueSource(strings = {
        "><references>c3</references></eAnnotations>",
        "><references/></eAnnotations>",
        "><references href=\"#c3\"/></eAnnotations>",
        "><references xsi:type=\"ecore:EClass\" xmi:id=\"c4\" name=\"D\"/></eAnnotations>"
    })
    void aNestedNonContainmentReferenceIsExplained(String annotation) {
        EPackage ecore = TestMetamodels.load("ecore");
        String message = rootMessage(() -> FormatValidatorFactory.from(F).create().validate(ecoreModel(annotation, ""), ecore));
        assertTrue(message.contains("Reference 'references' of class EAnnotation is not a containment"), message);
        assertTrue(message.contains("references=\"id\""), message);
    }

    @Test
    void aNestedReferenceIsExplainedAlsoWhenEmfStopsAtAnotherError() {
        EPackage ecore = TestMetamodels.load("ecore");
        String feature = "<eStructuralFeatures xsi:type=\"ecore:EReference\" xmi:id=\"r5\" name=\"r\"><eType>c3</eType></eStructuralFeatures>";
        String message = rootMessage(() -> FormatValidatorFactory.from(F).create().validate(ecoreModel("/>", feature), ecore));
        assertTrue(message.contains("Reference 'eType' of class EReference is not a containment"), message);
    }

    @Test
    void containmentsAndAttributeReferencesAreNotAffected() {
        EPackage ecore = TestMetamodels.load("ecore");
        String text = ecoreModel("references=\"c3\"><details xmi:id=\"d6\" key=\"k\" value=\"v\"/></eAnnotations>", "");
        FormatValidatorFactory.from(F).create().validate(text, ecore);
    }
}
