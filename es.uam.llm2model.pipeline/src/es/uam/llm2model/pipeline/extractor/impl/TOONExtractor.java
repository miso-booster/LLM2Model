package es.uam.llm2model.pipeline.extractor.impl;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;

import com.fasterxml.jackson.databind.JsonNode;

import es.uam.llm2model.pipeline.format.RepresentationFormat;
import es.uam.llm2model.pipeline.format.ToonSupport;

/** Extracts an EMF model from TOON (https://toonformat.dev/), decoded to JSON in strict mode first. */
public class TOONExtractor extends JSONExtractor {

    @Override
    public EObject extract(String toonText, EPackage metamodel) {
        return super.extract(ToonSupport.toJson(toonText), metamodel);
    }

    /**
     * Unquoted TOON scalars may decode as numbers or booleans,
     * so any scalar value is accepted as a cross-reference ID.
     */
    @Override
    protected boolean isIdReference(JsonNode node) {
        return node.isValueNode() && !node.isNull();
    }

    @Override
    public RepresentationFormat getFormat() {
        return RepresentationFormat.TOON;
    }
}
