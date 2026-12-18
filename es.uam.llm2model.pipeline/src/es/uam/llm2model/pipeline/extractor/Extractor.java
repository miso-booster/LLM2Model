package es.uam.llm2model.pipeline.extractor;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;

import es.uam.llm2model.pipeline.format.RepresentationFormat;

/** Extracts an EMF model from its textual representation in a {@link RepresentationFormat}. */
public interface Extractor {

    /**
     * Parses the textual representation of a model as an EMF model.
     *
     * @param text      the serialized model
     * @param metamodel the metamodel of the model
     * @return the root {@link EObject} of the model
     * @throws RuntimeException if parsing fails or the model is invalid
     */
    EObject extract(String text, EPackage metamodel);

    /**
     * Returns the representation format supported by this extractor.
     *
     * @return the {@link RepresentationFormat} handled by this extractor
     */
    RepresentationFormat getFormat();
}