package es.uam.llm2model.pipeline.format.validator.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

/** Validates YAML models, with the same structure as JSON (see {@link JSONValidator}). */
public class YAMLValidator extends JSONValidator {

    public YAMLValidator() {
        super(new ObjectMapper(new YAMLFactory()), "YAML");
    }

    @Override
    protected boolean isIdReference(JsonNode node) {
        return node.isValueNode() && !node.isNull();
    }
}
