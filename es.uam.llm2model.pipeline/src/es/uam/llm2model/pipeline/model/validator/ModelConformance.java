package es.uam.llm2model.pipeline.model.validator;

import java.util.List;
import java.util.Map;

import org.eclipse.emf.common.util.Diagnostic;
import org.eclipse.emf.common.util.DiagnosticChain;
import org.eclipse.emf.common.util.TreeIterator;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.EValidator;
import org.eclipse.emf.ecore.impl.DynamicEObjectImpl;
import org.eclipse.emf.ecore.util.Diagnostician;
import org.eclipse.emf.ecore.util.EObjectValidator;
import org.eclipse.emf.ecore.util.EcoreUtil;

import es.uam.llm2model.pipeline.MetamodelPackages;

/**
 * Checks that an extracted model conforms to its metamodel: the types of the reference values and
 * EMF's validation (required features, multiplicities, ...).
 */
public final class ModelConformance {

    private ModelConformance() {
    }

    /**
     * EMF validation without the lower bound of the features that a model cannot or does not have to set
     * (see {@link MetamodelPackages#mustBeSet}).
     */
    private static final Diagnostician DIAGNOSTICIAN = new Diagnostician() {
        private final EObjectValidator validator = new EObjectValidator() {
            // Does not run the validators of the supertypes' packages: Ecore's one fails on dynamic objects
            @Override
            public boolean validate(EClass eClass, EObject eObject, DiagnosticChain diagnostics, Map<Object, Object> context) {
                return validate_EveryDefaultConstraint(eObject, diagnostics, context);
            }

            @Override
            protected boolean validate_MultiplicityConforms(EObject eObject, EStructuralFeature eStructuralFeature,
                    DiagnosticChain diagnostics, Map<Object, Object> context) {
                if (eStructuralFeature.isRequired() && !MetamodelPackages.mustBeSet(eStructuralFeature)) return true;
                return super.validate_MultiplicityConforms(eObject, eStructuralFeature, diagnostics, context);
            }
        };

        @Override
        protected boolean doValidate(EValidator eValidator, EClass eClass, EObject eObject, DiagnosticChain diagnostics,
                Map<Object, Object> context) {
            // dynamic metamodels have no generated validator: they use the plain EObjectValidator
            EValidator used = eObject instanceof DynamicEObjectImpl ? validator : eValidator;
            return super.doValidate(used, eClass, eObject, diagnostics, context);
        }
    };

    /**
     * @param root the root object of the model
     * @throws RuntimeException if the model does not conform to its metamodel
     */
    public static void checkModel(EObject root) {
        checkReferenceTypes(root);
        Diagnostic diagnostic = DIAGNOSTICIAN.validate(root);

        if (diagnostic.getSeverity() != Diagnostic.OK) {
            throw new RuntimeException("EMF validation failed:\n" + diagnosticToString(diagnostic));
        }
    }

    /** Checks the class of the values of each reference, which EMF does not check for dynamic objects. */
    private static void checkReferenceTypes(EObject root) {
        TreeIterator<EObject> objects = EcoreUtil.getAllContents(List.of(root), false);
        while (objects.hasNext()) {
            EObject object = objects.next();
            for (EReference ref : object.eClass().getEAllReferences()) {
                if (!object.eIsSet(ref)) continue;
                Object value = object.eGet(ref, false);
                for (Object target : value instanceof List<?> list ? list : List.of(value)) {
                    if (target instanceof EObject eObject && !eObject.eIsProxy()) {
                        MetamodelPackages.checkReferenceType(object, ref, eObject);
                    }
                }
            }
        }
    }

    /** Converts an EMF {@link Diagnostic} into a readable string. */
    private static String diagnosticToString(Diagnostic diagnostic) {
        StringBuilder sb = new StringBuilder();

        for (Diagnostic child : diagnostic.getChildren()) {
            sb.append("- ").append(child.getMessage()).append("\n");
        }

        return sb.toString();
    }
}
