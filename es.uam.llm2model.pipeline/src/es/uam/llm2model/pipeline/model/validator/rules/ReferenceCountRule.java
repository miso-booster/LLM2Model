package es.uam.llm2model.pipeline.model.validator.rules;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;

import es.uam.llm2model.pipeline.MetamodelPackages;
import es.uam.llm2model.pipeline.model.validator.ModelValidationRule;
import es.uam.llm2model.pipeline.model.validator.ModelValidationResult;

/**
 * Counts the cross references of a model: one per target. A link between opposite references is
 * counted once (see {@link MetamodelPackages#isCountedReference}).
 */
public class ReferenceCountRule implements ModelValidationRule {

    private final Integer expectedCount;

    public ReferenceCountRule(int expectedCount) {
        this.expectedCount = expectedCount;
    }

    /** Only reports the number of references; it never fails. */
    public ReferenceCountRule() {
        this.expectedCount = null;
    }

    @Override
    public ModelValidationResult validate(EObject model) {
        Set<EObject> visited = new HashSet<>();
        Set<List<Object>> selfOpposite = new HashSet<>();
        int actual = countReferences(model, visited, selfOpposite);

        if (expectedCount == null) {
            return new ModelValidationResult("ReferenceCount", true, "Got " + actual + " (no number requested)");
        }
        return ModelValidationResult.forCount("ReferenceCount", expectedCount, actual);
    }

    private int countReferences(EObject obj, Set<EObject> visited, Set<List<Object>> selfOpposite) {
        if (!visited.add(obj))
        	return 0;

        int count = 0;
        for (EReference ref : obj.eClass().getEAllReferences()) {
        	Object value = obj.eGet(ref);
            if (MetamodelPackages.isCountedReference(ref)) {
	            for (Object o : value instanceof List<?> list ? list : value == null ? List.of() : List.of(value)) {
	                if (!(o instanceof EObject target)) continue;
	                // a reference that is its own opposite holds the link at both objects
	                if (ref.getEOpposite() == ref && !selfOpposite.add(List.of(ref,
	                        obj == target ? Set.of(obj) : Set.of(obj, target)))) continue;
	                count++;
	            }
            } else if (ref.isContainment()) {
	            if (value instanceof List<?> list) {
	                for (Object o : list) {
	                    if (o instanceof EObject eo) {
	                        count += countReferences(eo, visited, selfOpposite);
	                    }
	                }
	            } else if (value instanceof EObject eo) {
	                count += countReferences(eo, visited, selfOpposite);
	            }
            }
        }

        return count;
    }
}
