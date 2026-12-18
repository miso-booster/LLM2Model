package es.uam.llm2model.pipeline.extractor;

import es.uam.llm2model.pipeline.extractor.impl.FlexmiExtractor;
import es.uam.llm2model.pipeline.extractor.impl.JSONCompactExtractor;
import es.uam.llm2model.pipeline.extractor.impl.RDFExtractor;
import es.uam.llm2model.pipeline.extractor.impl.JSONExtractor;
import es.uam.llm2model.pipeline.extractor.impl.JavaExtractor;
import es.uam.llm2model.pipeline.extractor.impl.XMIExtractor;
import es.uam.llm2model.pipeline.extractor.impl.TOONExtractor;
import es.uam.llm2model.pipeline.extractor.impl.YAMLExtractor;
import es.uam.llm2model.pipeline.format.RepresentationFormat;

/** Creates the {@link Extractor} of each {@link RepresentationFormat}. */
public enum ExtractorFactory {

    XML {
        @Override
        public Extractor create() {
            return new XMIExtractor();
        }
    },

    JSON {
        @Override
        public Extractor create() {
            return new JSONExtractor(); 
        }
    },

    YAML {
        @Override
        public Extractor create() {
            return new YAMLExtractor();
        }
    },

    JSONCOMPACT {
        @Override
        public Extractor create() {
            return new JSONCompactExtractor();
        }
    },

    TOON {
        @Override
        public Extractor create() {
            return new TOONExtractor();
        }
    },

    JAVA {
        @Override
        public Extractor create() {
            return new JavaExtractor();
        }
    },

    FLEXMI {
        @Override
        public Extractor create() {
            return new FlexmiExtractor();
        }
    },

    RDF {
        @Override
        public Extractor create() {
            return new RDFExtractor();
        }
    };

    /**
     * Creates an extractor instance associated with the enum constant.
     *
     * @return a new {@link Extractor}
     */
    public abstract Extractor create();

    /**
     * Returns the factory of a {@link RepresentationFormat}.
     *
     * @param format the model format
     * @return the corresponding factory
     * @throws IllegalArgumentException if the format has no extractor
     */
    public static ExtractorFactory from(RepresentationFormat format) {
        return switch (format) {
            case XML -> XML;
            case JSON -> JSON;
            case JSONCOMPACT -> JSONCOMPACT;
            case YAML -> YAML;
            case TOON -> TOON;
            case JAVA -> JAVA;
            case FLEXMI -> FLEXMI;
            case RDF -> RDF;
        };
    }
}
