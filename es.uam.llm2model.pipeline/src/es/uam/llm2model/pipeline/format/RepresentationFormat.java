package es.uam.llm2model.pipeline.format;

import es.uam.llm2model.pipeline.format.impl.FlexmiPromptRules;
import es.uam.llm2model.pipeline.format.impl.JSONCompactPromptRules;
import es.uam.llm2model.pipeline.format.impl.JSONPromptRules;
import es.uam.llm2model.pipeline.format.impl.JavaPromptRules;
import es.uam.llm2model.pipeline.format.impl.RDFPromptRules;
import es.uam.llm2model.pipeline.format.impl.TOONPromptRules;
import es.uam.llm2model.pipeline.format.impl.XMLPromptRules;
import es.uam.llm2model.pipeline.format.impl.YAMLPromptRules;

/**
 * Formats to represent metamodels (input) and models (output).
 * <p>
 * The prompt instructions of each format are in its {@link FormatPromptRules} class.
 */
public enum RepresentationFormat {

    /**
     * Standard XML/XMI format used by EMF.
     */
    XML(new XMLPromptRules()),

    /**
     * Simplified JSON representation (LLM-friendly).
     */
    JSON(new JSONPromptRules()),

    /**
     * Compact (minified) JSON: same structure as JSON without spaces
     * or line breaks, to reduce the number of tokens.
     */
    JSONCOMPACT(new JSONCompactPromptRules()),

    /**
     * YAML representation with the same structure as JSON (LLM-friendly).
     */
    YAML(new YAMLPromptRules()),

    /**
     * TOON (Token-Oriented Object Notation, https://toonformat.dev/)
     * with the same structure as JSON (LLM-friendly).
     */
    TOON(new TOONPromptRules()),

    /** RDF in Turtle syntax. */
    RDF(new RDFPromptRules()),

    /** Flexmi XML format (https://eclipse.org/epsilon/doc/flexmi/), parsed in strict mode. */
    FLEXMI(new FlexmiPromptRules()),

    JAVA(new JavaPromptRules());

    private final FormatPromptRules promptRules;

    RepresentationFormat(FormatPromptRules promptRules) {
        this.promptRules = promptRules;
    }

    /**
     * Instructions to interpret a metamodel given in this format.
     */
    public String getMetamodelRules() {
        return promptRules.getMetamodelRules();
    }

    /**
     * Instructions to output a model in this format.
     */
    public String getModelRules() {
        return promptRules.getModelRules();
    }

    /**
     * Returns a human-readable name of the format.
     *
     * @return format name as string
     */
    public String getDisplayName() {
        return switch (this) {
            case XML -> "XML";
            case JSON -> "JSON";
            case JSONCOMPACT -> "JSONCompact";
            case YAML -> "YAML";
            case TOON -> "TOON";
            case FLEXMI -> "Flexmi";
            case RDF -> "RDF";
            case JAVA -> "Java";
        };
    }

    /**
     * Returns a lowercase identifier (useful for prompts or file extensions).
     *
     * @return lowercase format name
     */
    public String getId() {
        return name().toLowerCase();
    }
}
