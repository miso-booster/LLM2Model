package es.uam.llm2model.pipeline.extractor.impl;

import es.uam.llm2model.pipeline.format.RepresentationFormat;

/** Extracts an EMF model from compact (minified) JSON, with the same structure as {@link JSONExtractor}. */
public class JSONCompactExtractor extends JSONExtractor {

    @Override
    public RepresentationFormat getFormat() {
        return RepresentationFormat.JSONCOMPACT;
    }
}
