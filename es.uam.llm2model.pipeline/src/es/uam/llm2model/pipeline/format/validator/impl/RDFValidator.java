package es.uam.llm2model.pipeline.format.validator.impl;

import org.eclipse.emf.ecore.EPackage;

import es.uam.llm2model.pipeline.format.RdfSupport;
import es.uam.llm2model.pipeline.format.validator.FormatValidator;

/** Validates RDF (Turtle) models against a metamodel (see {@link RdfSupport}). */
public class RDFValidator implements FormatValidator {

    @Override
    public void validate(String modelText, EPackage metamodel) {
        try {
            RdfSupport.load(modelText, metamodel);
        } catch (RuntimeException e) {
            throw new RuntimeException("Error validating RDF model", e);
        }
    }
}
