package es.uam.llm2model.pipeline.formatter;

import org.eclipse.emf.ecore.EPackage;

import es.uam.llm2model.pipeline.format.RepresentationFormat;

/**
 * Defines a formatter that converts a metamodel into a textual representation.
 */
public interface Formatter {

    /**
     * Converts the given metamodel into a textual format.
     *
     * @param metamodel the EMF metamodel
     * @return formatted representation
     */
    String format(EPackage metamodel);

    /**
     * Returns the format supported by this formatter.
     *
     * @return the model format
     */
    RepresentationFormat getFormat();

}