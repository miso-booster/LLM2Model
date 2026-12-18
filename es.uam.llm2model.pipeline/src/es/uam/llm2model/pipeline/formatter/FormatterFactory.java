package es.uam.llm2model.pipeline.formatter;

import es.uam.llm2model.pipeline.format.RepresentationFormat;
import es.uam.llm2model.pipeline.formatter.impl.FlexmiFormatter;
import es.uam.llm2model.pipeline.formatter.impl.JSONCompactFormatter;
import es.uam.llm2model.pipeline.formatter.impl.RDFFormatter;
import es.uam.llm2model.pipeline.formatter.impl.JSONFormatter;
import es.uam.llm2model.pipeline.formatter.impl.XMIFormatter;
import es.uam.llm2model.pipeline.formatter.impl.TOONFormatter;
import es.uam.llm2model.pipeline.formatter.impl.YAMLFormatter;

/** Creates the {@link Formatter} of each {@link RepresentationFormat}. */
public enum FormatterFactory {

    XML {
        @Override
        public Formatter create() {
            return new XMIFormatter();
        }
    },

    JSON {
        @Override
        public Formatter create() {
            return new JSONFormatter();
        }
    },

    YAML {
        @Override
        public Formatter create() {
            return new YAMLFormatter();
        }
    },

    JSONCOMPACT {
        @Override
        public Formatter create() {
            return new JSONCompactFormatter();
        }
    },

    TOON {
        @Override
        public Formatter create() {
            return new TOONFormatter();
        }
    },

    FLEXMI {
        @Override
        public Formatter create() {
            return new FlexmiFormatter();
        }
    },

    RDF {
        @Override
        public Formatter create() {
            return new RDFFormatter();
        }
    };

    /**
     * Creates a formatter instance associated with the enum constant.
     *
     * @return a new {@link Formatter}
     */
    public abstract Formatter create();

    /**
     * Returns the factory of a {@link RepresentationFormat}.
     *
     * @param format the metamodel format
     * @return the corresponding factory
     * @throws IllegalArgumentException if the format has no formatter
     */
    public static FormatterFactory from(RepresentationFormat format) {
        return switch (format) {
            case XML -> XML;
            case JSON -> JSON;
            case JSONCOMPACT -> JSONCOMPACT;
            case YAML -> YAML;
            case TOON -> TOON;
            case JAVA ->
                throw new IllegalArgumentException("Formatter not implemented for: " + format);
            case FLEXMI -> FLEXMI;
            case RDF -> RDF;
        };
    }
}
