package es.uam.llm2model.pipeline.model.validator.rules;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.emf.ecore.EObject;

import es.uam.llm2model.pipeline.model.validator.ModelValidationRule;
import es.uam.llm2model.pipeline.model.validator.ModelValidationResult;

public class InstanceCountRule implements ModelValidationRule {

    private final int expectedCount;

    public InstanceCountRule(int expectedCount) {
        this.expectedCount = expectedCount;
    }

    @Override
    public ModelValidationResult validate(EObject model) {
        int actual = countInstances(model);

        return ModelValidationResult.forCount("InstanceCount", expectedCount, actual);
    }

    private int countInstances(EObject obj) {
        Set<EObject> visited = new HashSet<>();
        return dfs(obj, visited);
    }

    private int dfs(EObject obj, Set<EObject> visited) {
        if (!visited.add(obj)) return 0;

        int count = 1;

        for (var ref : obj.eClass().getEAllReferences()) {
            if (!ref.isContainment()) continue;

            Object value = obj.eGet(ref);

            if (value instanceof List<?> list) {
                for (Object o : list) {
                    if (o instanceof EObject eo) {
                        count += dfs(eo, visited);
                    }
                }
            } else if (value instanceof EObject eo) {
                count += dfs(eo, visited);
            }
        }

        return count;
    }
}
