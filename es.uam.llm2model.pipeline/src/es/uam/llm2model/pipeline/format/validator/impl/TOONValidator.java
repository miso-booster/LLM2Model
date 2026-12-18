package es.uam.llm2model.pipeline.format.validator.impl;

import org.eclipse.emf.ecore.EPackage;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import es.uam.llm2model.pipeline.format.ToonSupport;

/** Validates TOON models, decoded to JSON in strict mode and checked as JSON (see {@link JSONValidator}). */
public class TOONValidator extends JSONValidator {

    public TOONValidator() {
        super(new ObjectMapper(), "TOON");
    }

    @Override
    public void validate(String modelText, EPackage metamodel) {
        super.validate(ToonSupport.toJson(modelText), metamodel);
    }

    /** Any scalar value is accepted as a cross-reference ID. */
    @Override
    protected boolean isIdReference(JsonNode node) {
        return node.isValueNode() && !node.isNull();
    }
}
