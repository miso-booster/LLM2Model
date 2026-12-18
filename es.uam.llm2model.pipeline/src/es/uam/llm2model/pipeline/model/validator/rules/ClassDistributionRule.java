package es.uam.llm2model.pipeline.model.validator.rules;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;

import es.uam.llm2model.experiment.FeasibilityCheck;
import es.uam.llm2model.pipeline.MetamodelPackages;
import es.uam.llm2model.pipeline.model.validator.ModelValidationResult;
import es.uam.llm2model.pipeline.model.validator.ModelValidationRule;

/**
 * Fails when a class takes too many instances: more than half of them, or more than twice its even
 * share in a metamodel with few concrete classes, unless the metamodel forces it.
 */
public class ClassDistributionRule implements ModelValidationRule {

    private static final double MAX_SHARE = 0.5;

    @Override
    public ModelValidationResult validate(EObject model) {
        Map<EClass, Integer> counts = new HashMap<>();
        counts.merge(model.eClass(), 1, Integer::sum);
        model.eAllContents().forEachRemaining(instance -> counts.merge(instance.eClass(), 1, Integer::sum));

        int instances = counts.values().stream().mapToInt(Integer::intValue).sum();
        Map.Entry<EClass, Integer> top = counts.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow();

        EPackage metamodel = rootPackage(model.eClass());
        long concreteClasses = concreteClasses(MetamodelPackages.allClassifiers(metamodel));
        double limit = Math.max(MAX_SHARE * instances, 2.0 * instances / Math.max(1, Math.min(instances, concreteClasses)));
        // Only needed for a model about to fail, which is the expensive and unusual case
        if (top.getValue() > limit) {
            limit = Math.max(limit, FeasibilityCheck.unavoidableInstances(metamodel, top.getKey(), instances));
        }

        // With more classes than instances, full coverage is impossible: the requested instances explain it
        String requested = counts.size() < concreteClasses ? "; " + instances + " instances requested" : "";
        return new ModelValidationResult("ClassDistribution", top.getValue() <= limit, String.format(Locale.ROOT,
                "classes used=%d/%d (%s%%%s); Most instantiated class: %s %d/%d (%.1f%%, limit=%s)",
                counts.size(), concreteClasses, withoutZeroDecimal(100.0 * counts.size() / concreteClasses), requested,
                top.getKey().getName(), top.getValue(), instances, 100.0 * top.getValue() / instances,
                withoutZeroDecimal(limit)));
    }

    /** 100 or 11.9, with one decimal only if it is not zero. */
    private static String withoutZeroDecimal(double value) {
        String text = String.format(Locale.ROOT, "%.1f", value);
        return text.endsWith(".0") ? text.substring(0, text.length() - 2) : text;
    }

    static EPackage rootPackage(EClass eClass) {
        EPackage ePackage = eClass.getEPackage();
        while (ePackage.getESuperPackage() != null) ePackage = ePackage.getESuperPackage();
        return ePackage;
    }

    static long concreteClasses(List<EClassifier> classifiers) {
        return classifiers.stream().filter(c -> c instanceof EClass k && !k.isAbstract() && !k.isInterface()).count();
    }
}
