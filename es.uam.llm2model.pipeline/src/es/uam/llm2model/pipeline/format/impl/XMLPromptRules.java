package es.uam.llm2model.pipeline.format.impl;

import es.uam.llm2model.pipeline.format.FormatPromptRules;
import es.uam.llm2model.pipeline.format.RepresentationFormat;

/**
 * Prompt instructions of the {@link RepresentationFormat#XML} format.
 * <p>
 * Standard XML/XMI format used by EMF.
 */
public class XMLPromptRules implements FormatPromptRules {

        @Override
        public String getMetamodelRules() {
            return """
			- The input metamodel is a valid XML/XMI following EMF XMI serialization conventions.
            """;
        }

		@Override
		public String getModelRules() {
			return """
			- Output ONLY valid XML/XMI
			- Use proper namespaces
			- Follow EMF XMI serialization conventions
			- References MUST be encoded as attributes using object IDs (e.g., worksAt="_id")
			- The value of a reference is the xmi:id itself, never a path such as "#//item7" or "//item7" (a metamodel names its own classes with such paths, a model does not)
			- Do NOT create nested elements for non-containment references
			- Each object must have a unique xmi:id if referenced
			- Containment references MUST be represented as nested XML elements
			- Non-containment references MUST be represented as attributes (ID references)
            """;
		}
}
