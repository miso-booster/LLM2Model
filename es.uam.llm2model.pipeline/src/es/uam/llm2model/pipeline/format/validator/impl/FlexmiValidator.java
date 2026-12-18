package es.uam.llm2model.pipeline.format.validator.impl;

import org.eclipse.emf.ecore.EPackage;

import es.uam.llm2model.pipeline.format.FlexmiSupport;
import es.uam.llm2model.pipeline.format.validator.FormatValidator;

/** Validates Flexmi models in strict mode: any Flexmi warning makes the model invalid. */
public class FlexmiValidator implements FormatValidator {

    @Override
    public void validate(String modelText, EPackage metamodel) {
        try {
            FlexmiSupport.load(modelText, metamodel);
        } catch (RuntimeException e) {
            throw new RuntimeException("Error validating Flexmi model", e);
        }
    }
}
