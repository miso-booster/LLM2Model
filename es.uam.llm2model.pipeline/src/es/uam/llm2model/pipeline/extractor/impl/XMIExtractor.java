package es.uam.llm2model.pipeline.extractor.impl;


import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.*;

import es.uam.llm2model.pipeline.extractor.Extractor;
import es.uam.llm2model.pipeline.format.RepresentationFormat;
import es.uam.llm2model.pipeline.format.XmiSupport;

/** Extracts an EMF model from its XMI representation. */
public class XMIExtractor implements Extractor {

    /**
     * Parses an XMI text as an EMF model.
     *
     * @param xmiText   the XMI text
     * @param metamodel the metamodel of the model
     * @return the root {@link EObject} of the model
     * @throws RuntimeException if parsing fails or the model is empty
     */
    @Override
    public EObject extract(String xmiText, EPackage metamodel) {

        try {
            // Load the XMI, checking explicit container references, as the validator does
            Resource resource = XmiSupport.load(xmiText, metamodel, null);

            // 6. Validate content
            if (resource.getContents().isEmpty()) {
                throw new RuntimeException("Parsed model is empty");
            }

            // 7. Return root EObject
            return resource.getContents().get(0);

        } catch (Exception e) {
            throw new RuntimeException("Error parsing XMI from LLM output", e);
        }
    }
    
    /** @return {@link RepresentationFormat#XML} */
    @Override
    public RepresentationFormat getFormat() {
        return RepresentationFormat.XML;
    }
}