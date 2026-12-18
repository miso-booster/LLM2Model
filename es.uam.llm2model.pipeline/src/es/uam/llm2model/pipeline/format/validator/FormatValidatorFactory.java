package es.uam.llm2model.pipeline.format.validator;

import es.uam.llm2model.pipeline.format.RepresentationFormat;
import es.uam.llm2model.pipeline.format.validator.impl.FlexmiValidator;
import es.uam.llm2model.pipeline.format.validator.impl.JSONCompactValidator;
import es.uam.llm2model.pipeline.format.validator.impl.RDFValidator;
import es.uam.llm2model.pipeline.format.validator.impl.JSONValidator;
import es.uam.llm2model.pipeline.format.validator.impl.JavaFormatValidator;
import es.uam.llm2model.pipeline.format.validator.impl.XMIValidator;
import es.uam.llm2model.pipeline.format.validator.impl.TOONValidator;
import es.uam.llm2model.pipeline.format.validator.impl.YAMLValidator;

/** Creates the {@link FormatValidator} of each {@link RepresentationFormat}. */
public enum FormatValidatorFactory {

    /**
     * Validator for XML/XMI models.
     */
    XML {
        @Override
        public FormatValidator create() {
            return new XMIValidator();
        }
    },

    /**
     * Validator for JSON models.
     */
    JSON {
        @Override
        public FormatValidator create() {
            return new JSONValidator();
        }
    },

    /**
     * Validator for YAML models.
     */
    YAML {
        @Override
        public FormatValidator create() {
            return new YAMLValidator();
        }
    },

    /**
     * Validator for compact (minified) JSON models.
     */
    JSONCOMPACT {
        @Override
        public FormatValidator create() {
            return new JSONCompactValidator();
        }
    },

    /**
     * Validator for TOON models.
     */
    TOON {
        @Override
        public FormatValidator create() {
            return new TOONValidator();
        }
    },

    /**
     * Validator for Flexmi models (strict mode).
     */
    FLEXMI {
        @Override
        public FormatValidator create() {
            return new FlexmiValidator();
        }
    },

    /**
     * Validator for RDF (Turtle) models.
     */
    RDF {
        @Override
        public FormatValidator create() {
            return new RDFValidator();
        }
    },

    JAVA {
		@Override
		public FormatValidator create() {
			return new JavaFormatValidator();
		}
    };

    /**
     * Creates a validator instance associated with the enum constant.
     *
     * @return a new {@link Validator}
     */
    public abstract FormatValidator create();

    /**
     * Returns the factory of a {@link RepresentationFormat}.
     *
     * @param format the model format
     * @return the corresponding factory
     * @throws IllegalArgumentException if the format has no validator
     */
    public static FormatValidatorFactory from(RepresentationFormat format) {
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
