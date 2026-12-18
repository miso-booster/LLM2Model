package es.uam.llm2model.pipeline.formatter.impl;

import org.eclipse.emf.ecore.EPackage;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import es.uam.llm2model.pipeline.format.RepresentationFormat;

/** Serializes a metamodel to compact (minified) JSON, with the same structure as {@link JSONFormatter}. */
public class JSONCompactFormatter extends JSONFormatter {

    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public String format(EPackage metamodel) {
        try {
            return mapper.writeValueAsString(mapper.readTree(super.format(metamodel)));
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Error compacting JSON metamodel", e);
        }
    }

    @Override
    public RepresentationFormat getFormat() {
        return RepresentationFormat.JSONCOMPACT;
    }
}
