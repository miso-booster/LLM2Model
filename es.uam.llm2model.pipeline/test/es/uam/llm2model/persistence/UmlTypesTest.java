package es.uam.llm2model.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EPackage;
import org.junit.jupiter.api.Test;

import es.uam.llm2model.testutil.TestMetamodels;

/** Loading UML maps the types of Types.ecore, not available outside Eclipse, to Ecore data types. */
class UmlTypesTest {

    @Test
    void umlAttributeTypesAreResolved() {
        EPackage uml = TestMetamodels.load("UML");
        uml.eAllContents().forEachRemaining(o -> {
            if (o instanceof EAttribute a) {
                assertFalse(a.getEType().eIsProxy(), a.getName());
                assertNotNull(a.getEType().getName(), a.getName());
                assertNotNull(a.getEType().getEPackage(), a.getName());
            }
        });
        EClass named = (EClass) uml.getEClassifier("NamedElement");
        assertEquals("EString", named.getEStructuralFeature("name").getEType().getName());
    }

}
