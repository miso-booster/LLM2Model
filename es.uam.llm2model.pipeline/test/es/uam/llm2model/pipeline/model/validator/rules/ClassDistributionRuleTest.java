package es.uam.llm2model.pipeline.model.validator.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.junit.jupiter.api.Test;

import es.uam.llm2model.pipeline.MetamodelPackages;
import es.uam.llm2model.pipeline.model.validator.ModelValidationResult;
import es.uam.llm2model.testutil.TestMetamodels;

/** Root contains any number of Items and Parts, and at most one Single and one Other. */
class ClassDistributionRuleTest {

    private static final EcoreFactory F = EcoreFactory.eINSTANCE;

    private final EPackage metamodel = F.createEPackage();
    private final EClass root = eClass("Root");
    private final EClass item = eClass("Item");
    private final EClass part = eClass("Part");
    private final EClass single = eClass("Single");
    private final EClass other = eClass("Other");

    private final EReference items = containment(root, "items", item, -1);
    private final EReference parts = containment(root, "parts", part, -1);
    private final EReference singles = containment(root, "single", single, 1);
    private final EReference others = containment(root, "other", other, 1);

    ClassDistributionRuleTest() {
        metamodel.setName("m");
        metamodel.setNsURI("http://example.org/distribution");
        metamodel.setNsPrefix("m");
        metamodel.getEClassifiers().addAll(List.of(root, item, part, single, other));
    }

    private static EClass eClass(String name) {
        EClass eClass = F.createEClass();
        eClass.setName(name);
        return eClass;
    }

    private static EReference containment(EClass owner, String name, EClass type, int upper) {
        EReference reference = F.createEReference();
        reference.setName(name);
        reference.setEType(type);
        reference.setUpperBound(upper);
        reference.setContainment(true);
        owner.getEStructuralFeatures().add(reference);
        return reference;
    }

    private EObject model(int itemCount, int partCount, boolean withSingleAndOther) {
        EObject model = EcoreUtil.create(root);
        for (int i = 0; i < itemCount; i++) add(model, items, EcoreUtil.create(item));
        for (int i = 0; i < partCount; i++) add(model, parts, EcoreUtil.create(part));
        if (withSingleAndOther) {
            model.eSet(singles, EcoreUtil.create(single));
            model.eSet(others, EcoreUtil.create(other));
        }
        return model;
    }

    @SuppressWarnings("unchecked")
    private static void add(EObject owner, EStructuralFeature feature, EObject child) {
        ((List<EObject>) owner.eGet(feature)).add(child);
    }

    private static ModelValidationResult validate(EObject model) {
        ModelValidationResult result = new ClassDistributionRule().validate(model);
        assertEquals("ClassDistribution", result.getRuleName());
        return result;
    }

    @Test
    void anEvenModelPasses() {
        ModelValidationResult result = validate(model(3, 4, true));
        assertTrue(result.isSuccess(), result.getMessage());
        assertEquals("classes used=5/5 (100%); Most instantiated class: Part 4/10 (40.0%, limit=5)", result.getMessage());
    }

    @Test
    void aClassMayTakeHalfOfTheInstances() {
        assertTrue(validate(model(5, 4, false)).isSuccess());
    }

    @Test
    void aClassWithTooManyInstancesFails() {
        ModelValidationResult result = validate(model(9, 0, false));
        assertFalse(result.isSuccess());
        assertEquals("classes used=2/5 (40%; 10 instances requested); Most instantiated class: Item 9/10 (90.0%, limit=5)", result.getMessage());
    }

    @Test
    void usingFewClassesIsAcceptedIfNoneTakesTooManyInstances() {
        assertTrue(validate(model(5, 4, false)).getMessage().contains("classes used=3/5 (60%"));
        assertTrue(validate(model(5, 4, false)).isSuccess());
    }

    /** With two concrete classes, a Map and the rest Concepts is the only possible model. */
    @Test
    void mindMapPassesAsItsDistributionIsForced() {
        EPackage mindMap = TestMetamodels.load("MindMap");
        EClass map = (EClass) MetamodelPackages.classifier(mindMap, "Map");
        EClass concept = (EClass) MetamodelPackages.classifier(mindMap, "Concept");
        EObject model = MetamodelPackages.create(map);
        EObject top = MetamodelPackages.create(concept);
        model.eSet(map.getEStructuralFeature("root"), top);
        for (int i = 0; i < 8; i++) add(top, concept.getEStructuralFeature("subConcepts"), MetamodelPackages.create(concept));
        assertTrue(validate(model).isSuccess());
    }

    /** In a model of two instances, each class has half of them. */
    @Test
    void theSmallestModelsPass() {
        assertTrue(validate(EcoreUtil.create(root)).isSuccess());
        assertTrue(validate(model(1, 0, false)).isSuccess());
    }

    /** A Root and only Comments is the case seen in the experiments, in a metamodel of 193 classes. */
    @Test
    void umlWithOnlyCommentsFails() {
        EPackage uml = TestMetamodels.load("UML");
        EClass packageClass = (EClass) MetamodelPackages.classifier(uml, "Package");
        EClass comment = (EClass) MetamodelPackages.classifier(uml, "Comment");
        EObject model = MetamodelPackages.create(packageClass);
        for (int i = 0; i < 99; i++) add(model, packageClass.getEStructuralFeature("ownedComment"), MetamodelPackages.create(comment));

        ModelValidationResult result = validate(model);
        assertFalse(result.isSuccess());
        assertTrue(result.getMessage().contains("Most instantiated class: Comment 99/100 (99.0%, limit=50)"), result.getMessage());
    }

    /** A Comment can only contain Comments, but the model could have had another root. */
    @Test
    void aRootThatOnlyHoldsItsOwnClassDoesNotExcuseTheModel() {
        EPackage uml = TestMetamodels.load("UML");
        EClass comment = (EClass) MetamodelPackages.classifier(uml, "Comment");
        EObject model = MetamodelPackages.create(comment);
        for (int i = 0; i < 9; i++) add(model, comment.getEStructuralFeature("ownedComment"), MetamodelPackages.create(comment));

        ModelValidationResult result = validate(model);
        assertFalse(result.isSuccess(), result.getMessage());
        assertEquals("classes used=1/193 (0.5%; 10 instances requested); Most instantiated class: Comment 10/10 (100.0%, limit=5)", result.getMessage());
    }

    /** A class forced by the upper bounds of the metamodel does not make the rule fail. */
    @Test
    void whatTheMetamodelForcesPasses() {
        parts.setUpperBound(0);
        ModelValidationResult result = validate(model(7, 0, true));
        assertTrue(result.isSuccess(), result.getMessage());
        assertTrue(result.getMessage().contains("limit=7)"), result.getMessage());
    }

    @Test
    void moreThanWhatTheMetamodelForcesFails() {
        parts.setUpperBound(0);
        ModelValidationResult result = validate(model(9, 0, false));
        assertFalse(result.isSuccess(), result.getMessage());
    }
}
