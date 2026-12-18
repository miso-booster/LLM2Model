package es.uam.llm2model.pipeline.model.validator;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.emf.ecore.EObject;

public class ModelValidationEngine {
    private final List<ModelValidationRule> rules = new ArrayList<>();

    public void addRules(ModelValidationRule... rules) {
        this.rules.addAll(List.of(rules));
    }

    public void addRule(ModelValidationRule rule) {
    	this.rules.add(rule);
    }

    public List<ModelValidationResult> validate(EObject model) {
        List<ModelValidationResult> results = new ArrayList<>();

        for (ModelValidationRule rule : this.rules) {
            results.add(rule.validate(model));
        }

        return results;
    }
}