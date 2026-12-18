package es.uam.llm2model.pipeline.format.validator.impl;

import com.fasterxml.jackson.databind.ObjectMapper;

/** Validates compact (minified) JSON models, with the same rules as {@link JSONValidator}. */
public class JSONCompactValidator extends JSONValidator {

    public JSONCompactValidator() {
        super(new ObjectMapper(), "JSONCompact");
    }
}
