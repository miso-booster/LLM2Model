package es.uam.llm2model.pipeline.model.validator;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;

/**
 * Checks that the cross references of a model stay inside the model.
 */
public final class ReferenceCheck {

    private ReferenceCheck() { }

    /** Fails if a cross reference points to an object outside the containment tree of the model. */
    public static void checkReferencesInModel(EObject root) {
        if (root == null) return;
        List<EObject> objects = new ArrayList<>();
        objects.add(root);
        root.eAllContents().forEachRemaining(objects::add);
        for (EObject source : objects) {
            for (EReference reference : source.eClass().getEAllReferences()) {
                if (reference.isContainment() || reference.isContainer() || !source.eIsSet(reference)) continue;
                Object value = source.eGet(reference);
                List<?> targets = value instanceof List<?> list ? list : List.of(value);
                for (Object t : targets) {
                    if (t instanceof EObject target && !org.eclipse.emf.ecore.util.EcoreUtil.isAncestor(root, target)) {
                        throw new RuntimeException("Reference '" + reference.getName() + "' of a " + source.eClass().getName()
                                + " points to a " + target.eClass().getName()
                                + " that is not part of the model (it is not contained, directly or indirectly, in the root "
                                + root.eClass().getName() + ")");
                    }
                }
            }
        }
    }
}
