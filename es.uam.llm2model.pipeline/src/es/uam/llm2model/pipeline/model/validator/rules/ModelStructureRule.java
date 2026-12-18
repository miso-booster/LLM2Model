package es.uam.llm2model.pipeline.model.validator.rules;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;

import es.uam.llm2model.pipeline.MetamodelPackages;
import es.uam.llm2model.pipeline.model.validator.ModelValidationResult;
import es.uam.llm2model.pipeline.model.validator.ModelValidationRule;

/**
 * Reports the shape of a model; it never fails.
 * <ul>
 * <li>Class distribution: the normalized entropy of the instance counts per class (0: all in one
 * class; 1: an even spread).</li>
 * <li>Depth: the levels of the containment tree, with the root as level 1.</li>
 * </ul>
 */
public class ModelStructureRule implements ModelValidationRule {

    @Override
    public ModelValidationResult validate(EObject model) {
        Map<EClass, Integer> counts = new HashMap<>();
        counts.merge(model.eClass(), 1, Integer::sum);
        model.eAllContents().forEachRemaining(instance -> counts.merge(instance.eClass(), 1, Integer::sum));
        int instances = counts.values().stream().mapToInt(Integer::intValue).sum();

        long concreteClasses = ClassDistributionRule.concreteClasses(
                MetamodelPackages.allClassifiers(ClassDistributionRule.rootPackage(model.eClass())));
        long mostClasses = Math.min(instances, concreteClasses);

        double entropy = 0;
        for (int count : counts.values()) {
            double share = (double) count / instances;
            entropy -= share * Math.log(share);
        }
        // With a single possible class there is no spread to measure
        String distribution = mostClasses > 1 ? String.format(Locale.ROOT, "%.2f", entropy / Math.log(mostClasses)) : "N/A";

        return new ModelValidationResult("ModelStructure", true, "class distribution=" + distribution + "; depth=" + depth(model));
    }

    private static int depth(EObject instance) {
        int deepest = 0;
        for (EObject child : instance.eContents()) deepest = Math.max(deepest, depth(child));
        return deepest + 1;
    }
}
