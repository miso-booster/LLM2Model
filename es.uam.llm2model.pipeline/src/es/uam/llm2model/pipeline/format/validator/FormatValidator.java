package es.uam.llm2model.pipeline.format.validator;

import org.eclipse.emf.ecore.EPackage;

public interface FormatValidator {
	
    void validate(String modelText, EPackage metamodel);

}
