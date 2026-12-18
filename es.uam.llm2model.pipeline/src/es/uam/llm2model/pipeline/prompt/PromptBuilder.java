package es.uam.llm2model.pipeline.prompt;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Builds a prompt from sections, each with one or more lines. */
public class PromptBuilder {

    /**
     * Stores sections and their associated lines.
     * LinkedHashMap preserves insertion order.
     */
    private final Map<PromptSection, List<String>> sections = new LinkedHashMap<>();

    /**
     * Adds a line to a section.
     *
     * @return this builder
     */
    @SuppressWarnings("unused")
	public PromptBuilder addLine(PromptSection section, String line) {
        sections.computeIfAbsent(section, k -> new ArrayList<>()).add(line);
        return this;
    }

    /**
     * Adds a multi-line block to a section.
     *
     * @return this builder
     */
    public PromptBuilder addBlock(PromptSection section, String block) {
        return addLine(section, block);
    }

    /**
     * Adds several lines to a section.
     *
     * @return this builder
     */
    @SuppressWarnings("unused")
	public PromptBuilder addLines(PromptSection section, List<String> lines) {
        sections.computeIfAbsent(section, k -> new ArrayList<>()).addAll(lines);
        return this;
    }

    /** Builds the prompt: each section is its name followed by its lines. */
    public String build() {
        StringBuilder sb = new StringBuilder();

        for (Map.Entry<PromptSection, List<String>> entry : sections.entrySet()) {
            sb.append(entry.getKey().name()).append(":\n");

            for (String line : entry.getValue()) {
                sb.append(line).append("\n");
            }

            sb.append("\n");
        }

        return sb.toString();
    }

    /**
     * Clears all sections.
     */
    public void clear() {
        sections.clear();
    }
}