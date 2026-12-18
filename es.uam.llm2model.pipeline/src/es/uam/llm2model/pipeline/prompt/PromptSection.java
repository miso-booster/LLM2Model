package es.uam.llm2model.pipeline.prompt;

/** The sections of a prompt. */
public enum PromptSection {

    /** The role of the LLM. */
    SYSTEM,

    /**
     * Describes the task the LLM must perform.
     */
    TASK,

    /**
     * Specifies constraints that the generated output must satisfy.
     */
    CONSTRAINTS,

    /**
     * Provides contextual information such as the input metamodel.
     */
    CONTEXT,

    /**
     * Optional section containing examples (few-shot learning).
     */
    EXAMPLES,

    /**
     * Optional section describing the expected output format explicitly.
     */
    OUTPUT_FORMAT
}