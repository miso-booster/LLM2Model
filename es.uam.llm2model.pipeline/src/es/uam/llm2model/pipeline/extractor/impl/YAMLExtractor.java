package es.uam.llm2model.pipeline.extractor.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

import es.uam.llm2model.pipeline.format.RepresentationFormat;

/**
 * Extracts an EMF model from YAML, with the same structure as {@link JSONExtractor}.
 * Any scalar value is accepted as a cross-reference ID.
 */
public class YAMLExtractor extends JSONExtractor {

    public YAMLExtractor() {
        super(new ObjectMapper(new YAMLFactory()));
    }

    @Override
    protected boolean isIdReference(JsonNode node) {
        return node.isValueNode() && !node.isNull();
    }

    @Override
    public RepresentationFormat getFormat() {
        return RepresentationFormat.YAML;
    }
}
