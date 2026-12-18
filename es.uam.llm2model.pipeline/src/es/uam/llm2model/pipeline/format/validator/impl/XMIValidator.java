package es.uam.llm2model.pipeline.format.validator.impl;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.*;

import es.uam.llm2model.pipeline.format.XmiSupport;
import es.uam.llm2model.pipeline.format.validator.FormatValidator;
import es.uam.llm2model.pipeline.model.validator.ModelConformance;

/**
 * Validates an XMI model against a metamodel: it must parse, have a single root and conform to the
 * metamodel (see {@link ModelConformance}).
 */
public class XMIValidator implements FormatValidator {

    /**
     * Validates an XMI model against the given metamodel.
     *
     * @param modelText the XMI text of the model
     * @param metamodel the metamodel
     * @throws RuntimeException if parsing or validation fails
     */
    @Override
    public void validate(String modelText, EPackage metamodel) {
        try {
            // ======================
            // CLEAN LLM OUTPUT
            // ======================
            modelText = modelText
                    .replaceAll("```xml", "")
                    .replaceAll("```", "")
                    .trim();

            // ======================
            // LOAD RESOURCE
            // ======================
            Resource resource = XmiSupport.load(modelText, metamodel, null);

            if (resource.getContents().isEmpty()) {
                throw new RuntimeException("XMI contains no root object");
            }

            EObject root = resource.getContents().get(0);

            // ======================
            // VALIDATE WITH EMF
            // ======================
            ModelConformance.checkModel(root);

        } catch (Exception e) {
            throw new RuntimeException("Error validating XMI model", e);
        }
    }
}
