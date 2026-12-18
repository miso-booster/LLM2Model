package es.uam.llm2model.pipeline.model.validator;

import org.eclipse.emf.ecore.EObject;

public interface ModelValidationRule {
    ModelValidationResult validate(EObject model);
}