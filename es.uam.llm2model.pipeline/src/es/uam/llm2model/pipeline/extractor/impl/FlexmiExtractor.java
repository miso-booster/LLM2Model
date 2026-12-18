package es.uam.llm2model.pipeline.extractor.impl;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;

import es.uam.llm2model.pipeline.extractor.Extractor;
import es.uam.llm2model.pipeline.format.FlexmiSupport;
import es.uam.llm2model.pipeline.format.RepresentationFormat;

/**
 * Extracts an EMF model from a Flexmi XML representation
 * (https://eclipse.org/epsilon/doc/flexmi/) in strict mode.
 */
public class FlexmiExtractor implements Extractor {

    @Override
    public EObject extract(String text, EPackage metamodel) {
        try {
            return FlexmiSupport.load(text, metamodel).getContents().get(0);
        } catch (RuntimeException e) {
            throw new RuntimeException("Error parsing Flexmi EMF model", e);
        }
    }

    @Override
    public RepresentationFormat getFormat() {
        return RepresentationFormat.FLEXMI;
    }
}
