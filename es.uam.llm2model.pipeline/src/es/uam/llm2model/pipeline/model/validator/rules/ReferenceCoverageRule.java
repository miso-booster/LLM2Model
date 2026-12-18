package es.uam.llm2model.pipeline.model.validator.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;

import es.uam.llm2model.pipeline.MetamodelPackages;
import es.uam.llm2model.pipeline.model.validator.ModelValidationResult;
import es.uam.llm2model.pipeline.model.validator.ModelValidationRule;

/**
 * Reports the share of fillable cross references of a model that have a value, one per instance and
 * reference; it never fails.
 */
public class ReferenceCoverageRule implements ModelValidationRule {

    @Override
    public ModelValidationResult validate(EObject model) {
        List<EObject> instances = new ArrayList<>();
        instances.add(model);
        model.eAllContents().forEachRemaining(instances::add);

        int filled = 0;
        int fillable = 0;
        for (EObject instance : instances) {
            for (EReference reference : instance.eClass().getEAllReferences()) {
                if (reference.isContainment() || reference.isContainer() || reference.isTransient()
                        || !MetamodelPackages.isSettable(reference)) continue;
                if (!targets(instance, reference).isEmpty()) {
                    filled++;
                    fillable++;
                } else if (hasAvailableTarget(instance, reference, instances)) {
                    fillable++;
                }
            }
        }

        String coverage = fillable == 0 ? "N/A" : String.format(Locale.ROOT, "%.1f%%", 100.0 * filled / fillable);
        return new ModelValidationResult("ReferenceCoverage", true,
                "Filled " + filled + " of " + fillable + " fillable references; coverage=" + coverage);
    }

    private static boolean hasAvailableTarget(EObject instance, EReference reference, List<EObject> instances) {
        EReference opposite = reference.getEOpposite();
        for (EObject target : instances) {
            if (target == instance || !MetamodelPackages.isKindOf(reference.getEReferenceType(), target.eClass())) continue;
            if (opposite == null || !target.eClass().getEAllReferences().contains(opposite)) return true;
            int upper = opposite.getUpperBound();
            if (upper < 0 || targets(target, opposite).size() < upper) return true;
        }
        return false;
    }

    private static List<?> targets(EObject instance, EReference reference) {
        Object value = instance.eGet(reference);
        return value instanceof List<?> list ? list : value == null ? List.of() : List.of(value);
    }
}
