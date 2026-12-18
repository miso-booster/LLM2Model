package es.uam.llm2model.pipeline.extractor.impl;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;

import es.uam.llm2model.pipeline.extractor.Extractor;
import es.uam.llm2model.pipeline.format.RdfSupport;
import es.uam.llm2model.pipeline.format.RepresentationFormat;

/**
 * Extracts an EMF model from an RDF (Turtle) representation (see {@link RdfSupport}).
 */
public class RDFExtractor implements Extractor {

    @Override
    public EObject extract(String text, EPackage metamodel) {
        try {
            return RdfSupport.load(text, metamodel);
        } catch (RuntimeException e) {
            throw new RuntimeException("Error parsing RDF EMF model", e);
        }
    }

    @Override
    public RepresentationFormat getFormat() {
        return RepresentationFormat.RDF;
    }
}
