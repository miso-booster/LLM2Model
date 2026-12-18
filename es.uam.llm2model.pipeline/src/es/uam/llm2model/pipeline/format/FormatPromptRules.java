package es.uam.llm2model.pipeline.format;

/**
 * Prompt instructions of a {@link RepresentationFormat}: how to read a metamodel in the format and how
 * to write a model in it.
 */
public interface FormatPromptRules {

    /**
     * Instructions to interpret a metamodel given in this format.
     */
    String getMetamodelRules();

    /**
     * Instructions to output a model in this format.
     */
    String getModelRules();
}
