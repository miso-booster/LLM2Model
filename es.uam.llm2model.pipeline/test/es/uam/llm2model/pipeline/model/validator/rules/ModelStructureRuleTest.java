package es.uam.llm2model.pipeline.model.validator.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.junit.jupiter.api.Test;

import es.uam.llm2model.pipeline.model.validator.ModelValidationResult;

/** Root contains any number of Items and Parts, and a Part contains any number of Parts. */
class ModelStructureRuleTest {

    private static final EcoreFactory F = EcoreFactory.eINSTANCE;

    private final EPackage metamodel = F.createEPackage();
    private final EClass root = eClass("Root");
    private final EClass item = eClass("Item");
    private final EClass part = eClass("Part");

    private final EReference items = containment(root, "items", item);
    private final EReference parts = containment(root, "parts", part);
    private final EReference subParts = containment(part, "subParts", part);

    ModelStructureRuleTest() {
        metamodel.setName("m");
        metamodel.setNsURI("http://example.org/structure");
        metamodel.setNsPrefix("m");
        metamodel.getEClassifiers().addAll(List.of(root, item, part));
    }

    private static EClass eClass(String name) {
        EClass eClass = F.createEClass();
        eClass.setName(name);
        return eClass;
    }

    private static EReference containment(EClass owner, String name, EClass type) {
        EReference reference = F.createEReference();
        reference.setName(name);
        reference.setEType(type);
        reference.setUpperBound(-1);
        reference.setContainment(true);
        owner.getEStructuralFeatures().add(reference);
        return reference;
    }

    @SuppressWarnings("unchecked")
    private static EObject add(EObject owner, EReference reference, EObject child) {
        ((List<EObject>) owner.eGet(reference)).add(child);
        return child;
    }

    private static ModelValidationResult validate(EObject model) {
        ModelValidationResult result = new ModelStructureRule().validate(model);
        assertEquals("ModelStructure", result.getRuleName());
        assertTrue(result.isSuccess(), "a measure never fails");
        return result;
    }

    @Test
    void anEvenSpreadOverEveryClassIsOne() {
        EObject model = EcoreUtil.create(root);
        add(model, items, EcoreUtil.create(item));
        add(model, parts, EcoreUtil.create(part));
        assertEquals("class distribution=1.00; depth=2", validate(model).getMessage());
    }

    /** Shares of 0.1 and 0.9 over the 3 classes that 10 instances could use. */
    @Test
    void aSkewedSpreadIsLow() {
        EObject model = EcoreUtil.create(root);
        for (int i = 0; i < 9; i++) add(model, items, EcoreUtil.create(item));
        assertEquals("class distribution=0.30; depth=2", validate(model).getMessage());
    }

    /** Two instances can use two classes at most, however many the metamodel has. */
    @Test
    void theMaximumDependsOnTheInstancesToo() {
        EObject model = EcoreUtil.create(root);
        add(model, items, EcoreUtil.create(item));
        assertEquals("class distribution=1.00; depth=2", validate(model).getMessage());
    }

    /** The viewer reads this number, so it must not be written as -0.00. */
    @Test
    void allInOneClassIsZero() {
        EObject model = EcoreUtil.create(part);
        for (int i = 0; i < 4; i++) add(model, subParts, EcoreUtil.create(part));
        assertEquals("class distribution=0.00; depth=2", validate(model).getMessage());
    }

    @Test
    void aSingleInstanceHasNoDistributionAndOneLevel() {
        assertEquals("class distribution=N/A; depth=1", validate(EcoreUtil.create(root)).getMessage());
    }

    @Test
    void depthIsTheDeepestBranch() {
        EObject model = EcoreUtil.create(root);
        add(model, items, EcoreUtil.create(item));
        EObject first = add(model, parts, EcoreUtil.create(part));
        EObject second = add(first, subParts, EcoreUtil.create(part));
        add(second, subParts, EcoreUtil.create(part));
        assertTrue(validate(model).getMessage().endsWith("; depth=4"), validate(model).getMessage());
    }
}
