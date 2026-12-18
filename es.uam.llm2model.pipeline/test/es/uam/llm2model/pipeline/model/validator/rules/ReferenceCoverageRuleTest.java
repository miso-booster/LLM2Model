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

/**
 * Root contains Items and Owners. An Item has next (0..1 Item), tag (0..1 Tag, never instantiated)
 * and owner (0..1 Owner, opposite of Owner.item 0..1), plus references that never count: its
 * container, a derived one and a transient one.
 */
class ReferenceCoverageRuleTest {

    private static final EcoreFactory F = EcoreFactory.eINSTANCE;

    private final EPackage metamodel = F.createEPackage();
    private final EClass root = eClass("Root");
    private final EClass item = eClass("Item");
    private final EClass owner = eClass("Owner");
    private final EClass tag = eClass("Tag");

    private final EReference items = reference(root, "items", item, -1);
    private final EReference owners = reference(root, "owners", owner, -1);
    private final EReference next = reference(item, "next", item, 1);
    private final EReference itemOwner = reference(item, "owner", owner, 1);
    private final EReference ownerItem = reference(owner, "item", item, 1);

    ReferenceCoverageRuleTest() {
        metamodel.setName("m");
        metamodel.setNsURI("http://example.org/coverage");
        metamodel.setNsPrefix("m");
        metamodel.getEClassifiers().addAll(List.of(root, item, owner, tag));

        items.setContainment(true);
        owners.setContainment(true);
        itemOwner.setEOpposite(ownerItem);
        ownerItem.setEOpposite(itemOwner);
        reference(item, "tag", tag, 1);

        EReference parent = reference(item, "parent", root, 1);
        parent.setEOpposite(items);
        items.setEOpposite(parent);
        EReference computed = reference(item, "computed", item, 1);
        computed.setDerived(true);
        computed.setChangeable(false);
        computed.setVolatile(true);
        computed.setTransient(true);
        reference(item, "cache", item, 1).setTransient(true);
    }

    private static EClass eClass(String name) {
        EClass eClass = F.createEClass();
        eClass.setName(name);
        return eClass;
    }

    private static EReference reference(EClass owner, String name, EClass type, int upper) {
        EReference reference = F.createEReference();
        reference.setName(name);
        reference.setEType(type);
        reference.setUpperBound(upper);
        owner.getEStructuralFeatures().add(reference);
        return reference;
    }

    private EObject model(int itemCount, int ownerCount) {
        EObject model = EcoreUtil.create(root);
        for (int i = 0; i < itemCount; i++) addTo(model, items, EcoreUtil.create(item));
        for (int i = 0; i < ownerCount; i++) addTo(model, owners, EcoreUtil.create(owner));
        return model;
    }

    @SuppressWarnings("unchecked")
    private static void addTo(EObject model, EReference containment, EObject child) {
        ((List<EObject>) model.eGet(containment)).add(child);
    }

    private EObject child(EObject model, EReference containment, int index) {
        return ((List<?>) model.eGet(containment)).stream().map(EObject.class::cast).toList().get(index);
    }

    private static String message(EObject model) {
        ModelValidationResult result = new ReferenceCoverageRule().validate(model);
        assertEquals("ReferenceCoverage", result.getRuleName());
        assertTrue(result.isSuccess(), "it is a measure, not a requirement");
        return result.getMessage();
    }

    @Test
    void countsWhatIsFilledOfWhatCouldBe() {
        EObject model = model(2, 0);
        child(model, items, 0).eSet(next, child(model, items, 1));
        // next of both items could be filled; tag has no Tag and owner no Owner to point to
        assertEquals("Filled 1 of 2 fillable references; coverage=50.0%", message(model));
    }

    @Test
    void aReferenceWithoutAnotherInstanceToPointToIsNotFillable() {
        assertEquals("Filled 0 of 0 fillable references; coverage=N/A", message(model(1, 0)));
    }

    @Test
    void aFullyFilledModelIsAtOneHundredPercent() {
        EObject model = model(2, 0);
        child(model, items, 0).eSet(next, child(model, items, 1));
        child(model, items, 1).eSet(next, child(model, items, 0));
        assertEquals("Filled 2 of 2 fillable references; coverage=100.0%", message(model));
    }

    /** The link fills both ends, and the only Owner cannot take a second Item. */
    @Test
    void aFullOppositeEndLeavesNoTargetForTheOtherInstances() {
        EObject model = model(2, 1);
        child(model, items, 0).eSet(itemOwner, child(model, owners, 0));
        // filled: item0.owner, owner.item; empty but fillable: next of both items; item1.owner has no target left
        assertEquals("Filled 2 of 4 fillable references; coverage=50.0%", message(model));
    }

    @Test
    void anEmptyReferenceWithAFreeOppositeEndIsFillable() {
        // item0.owner, item1.owner, owner.item and next of both items
        assertEquals("Filled 0 of 5 fillable references; coverage=0.0%", message(model(2, 1)));
    }
}
