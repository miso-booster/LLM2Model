package es.uam.llm2model.pipeline.model.validator.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EDataType;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.junit.jupiter.api.Test;

import es.uam.llm2model.pipeline.MetamodelPackages;
import es.uam.llm2model.pipeline.model.validator.ModelValidationResult;
import es.uam.llm2model.testutil.TestMetamodels;

/**
 * A Base has the optional attributes a and b. An Item inherits them and adds the optional c, d and
 * number, plus attributes that never count: a required one, a derived one, a transient one and two
 * booleans. A Flags object only has an optional boolean.
 */
class OptionalAttributeCoverageRuleTest {

    private static final EcoreFactory F = EcoreFactory.eINSTANCE;

    private final EPackage metamodel = F.createEPackage();
    private final EClass base = eClass("Base");
    private final EClass item = eClass("Item");
    private final EClass plain = eClass("Plain");
    private final EClass flags = eClass("Flags");

    private final EAttribute a = attribute(base, "a", EcorePackage.Literals.ESTRING, 0, 1);
    private final EAttribute b = attribute(base, "b", EcorePackage.Literals.ESTRING, 0, 1);
    private final EAttribute c = attribute(item, "c", EcorePackage.Literals.ESTRING, 0, 1);
    private final EAttribute d = attribute(item, "d", EcorePackage.Literals.ESTRING, 0, -1);
    private final EAttribute number = attribute(item, "number", EcorePackage.Literals.EINT, 0, 1);
    private final EAttribute flag = attribute(item, "flag", EcorePackage.Literals.EBOOLEAN, 0, 1);
    private final EAttribute flagObject = attribute(item, "flagObject", EcorePackage.Literals.EBOOLEAN_OBJECT, 0, 1);
    private final EAttribute only = attribute(flags, "only", EcorePackage.Literals.EBOOLEAN, 0, 1);
    private final EAttribute required = attribute(item, "required", EcorePackage.Literals.ESTRING, 1, 1);
    private final EReference children = F.createEReference();

    OptionalAttributeCoverageRuleTest() {
        metamodel.setName("m");
        metamodel.setNsURI("http://example.org/attributes");
        metamodel.setNsPrefix("m");
        metamodel.getEClassifiers().addAll(List.of(base, item, plain, flags));
        item.getESuperTypes().add(base);

        EAttribute derived = attribute(item, "derived", EcorePackage.Literals.ESTRING, 0, 1);
        derived.setDerived(true);
        derived.setChangeable(false);
        derived.setVolatile(true);
        derived.setTransient(true);
        attribute(item, "cache", EcorePackage.Literals.ESTRING, 0, 1).setTransient(true);

        children.setName("children");
        children.setEType(item);
        children.setUpperBound(-1);
        children.setContainment(true);
        item.getEStructuralFeatures().add(children);
    }

    private static EClass eClass(String name) {
        EClass eClass = F.createEClass();
        eClass.setName(name);
        return eClass;
    }

    private static EAttribute attribute(EClass owner, String name, EDataType type, int lower, int upper) {
        EAttribute attribute = F.createEAttribute();
        attribute.setName(name);
        attribute.setEType(type);
        attribute.setLowerBound(lower);
        attribute.setUpperBound(upper);
        owner.getEStructuralFeatures().add(attribute);
        return attribute;
    }

    private static ModelValidationResult validate(EObject model) {
        ModelValidationResult result = new OptionalAttributeCoverageRule().validate(model);
        assertEquals("OptionalAttributeCoverage", result.getRuleName());
        return result;
    }

    @Test
    void passesAboveFortyPercentCountingInheritedAttributes() {
        EObject model = EcoreUtil.create(item);
        model.eSet(a, "x");
        model.eSet(b, "x");
        model.eSet(c, "x");
        ModelValidationResult result = validate(model);
        assertTrue(result.isSuccess(), result.getMessage());
        assertEquals("Filled 3 of 5 optional non-boolean attributes; coverage=60.0%; minimum=40%", result.getMessage());
    }

    @Test
    void exactlyFortyPercentIsNotEnough() {
        EObject model = EcoreUtil.create(item);
        model.eSet(a, "x");
        model.eSet(c, "x");
        ModelValidationResult result = validate(model);
        assertFalse(result.isSuccess());
        assertEquals("Filled 2 of 5 optional non-boolean attributes; coverage=40.0%; minimum=40%", result.getMessage());
    }

    @Test
    void requiredDerivedAndTransientAttributesDoNotCount() {
        EObject model = EcoreUtil.create(item);
        model.eSet(required, "x");
        assertEquals("Filled 0 of 5 optional non-boolean attributes; coverage=0.0%; minimum=40%", validate(model).getMessage());
    }

    @Test
    void countsAllTheInstancesOfTheModel() {
        EObject model = EcoreUtil.create(item);
        EObject child = EcoreUtil.create(item);
        @SuppressWarnings("unchecked")
        List<EObject> contained = (List<EObject>) model.eGet(children);
        contained.add(child);
        child.eSet(a, "x");
        assertEquals("Filled 1 of 10 optional non-boolean attributes; coverage=10.0%; minimum=40%", validate(model).getMessage());
    }

    @Test
    void aMultiValuedAttributeCountsOnce() {
        EObject model = EcoreUtil.create(item);
        @SuppressWarnings("unchecked")
        List<String> values = (List<String>) model.eGet(d);
        values.addAll(List.of("x", "y", "z"));
        assertEquals("Filled 1 of 5 optional non-boolean attributes; coverage=20.0%; minimum=40%", validate(model).getMessage());
    }

    /** EMF does not tell 0, the default value of an EInt, from a value never set. */
    @Test
    void aValueEqualToTheDefaultCountsAsEmpty() {
        EObject model = EcoreUtil.create(item);
        model.eSet(number, 0);
        assertEquals("Filled 0 of 5 optional non-boolean attributes; coverage=0.0%; minimum=40%", validate(model).getMessage());
        model.eSet(number, 7);
        assertEquals("Filled 1 of 5 optional non-boolean attributes; coverage=20.0%; minimum=40%", validate(model).getMessage());
    }

    @Test
    void booleansDoNotCountWhateverTheirValue() {
        EObject model = EcoreUtil.create(item);
        model.eSet(flag, true);
        model.eSet(flagObject, Boolean.TRUE);
        assertEquals("Filled 0 of 5 optional non-boolean attributes; coverage=0.0%; minimum=40%", validate(model).getMessage());
    }

    @Test
    void aModelWithOnlyBooleansPasses() {
        EObject model = EcoreUtil.create(flags);
        model.eSet(only, false);
        ModelValidationResult result = validate(model);
        assertTrue(result.isSuccess());
        assertEquals("Filled 0 of 0 optional non-boolean attributes; coverage=N/A; minimum=40%", result.getMessage());
    }

    /** UML's Boolean comes from Types.ecore, which is replaced by EBoolean when the metamodel is loaded. */
    @Test
    void umlBooleansAreRecognized() {
        EPackage uml = TestMetamodels.load("UML");
        EClass property = (EClass) MetamodelPackages.classifier(uml, "Property");
        EAttribute isStatic = (EAttribute) property.getEStructuralFeature("isStatic");
        assertEquals(boolean.class, isStatic.getEAttributeType().getInstanceClass());
    }

    @Test
    void aModelWithoutOptionalAttributesPasses() {
        ModelValidationResult result = validate(EcoreUtil.create(plain));
        assertTrue(result.isSuccess());
        assertEquals("Filled 0 of 0 optional non-boolean attributes; coverage=N/A; minimum=40%", result.getMessage());
    }
}
