package es.uam.llm2model.pipeline.model.validator.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EDataType;
import org.eclipse.emf.ecore.EObject;

import es.uam.llm2model.pipeline.MetamodelPackages;
import es.uam.llm2model.pipeline.model.validator.ModelValidationResult;
import es.uam.llm2model.pipeline.model.validator.ModelValidationRule;

/**
 * Passes when more than 40% of the optional attributes of the model's instances have a value.
 * Only settable attributes count, booleans are left out, and a value equal to the default counts as empty.
 */
public class OptionalAttributeCoverageRule implements ModelValidationRule {

    private static final int MINIMUM_PERCENT = 40;

    @Override
    public ModelValidationResult validate(EObject model) {
        List<EObject> instances = new ArrayList<>();
        instances.add(model);
        model.eAllContents().forEachRemaining(instances::add);

        int filled = 0;
        int optional = 0;
        for (EObject instance : instances) {
            for (EAttribute attribute : instance.eClass().getEAllAttributes()) {
                if (attribute.getLowerBound() != 0 || attribute.isTransient() || !MetamodelPackages.isSettable(attribute)
                        || isBoolean(attribute)) continue;
                optional++;
                if (instance.eIsSet(attribute)) filled++;
            }
        }

        String coverage = optional == 0 ? "N/A" : String.format(Locale.ROOT, "%.1f%%", 100.0 * filled / optional);
        return new ModelValidationResult("OptionalAttributeCoverage", optional == 0 || filled * 100L > optional * (long) MINIMUM_PERCENT,
                "Filled " + filled + " of " + optional + " optional non-boolean attributes; coverage=" + coverage + "; minimum=" + MINIMUM_PERCENT + "%");
    }

    private static boolean isBoolean(EAttribute attribute) {
        EDataType type = attribute.getEAttributeType();
        Class<?> instanceClass = type == null ? null : type.getInstanceClass();
        return instanceClass == boolean.class || instanceClass == Boolean.class;
    }
}
