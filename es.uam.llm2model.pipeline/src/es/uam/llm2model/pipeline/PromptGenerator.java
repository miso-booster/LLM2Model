package es.uam.llm2model.pipeline;

import es.uam.llm2model.pipeline.format.RepresentationFormat;
import es.uam.llm2model.pipeline.prompt.PromptBuilder;
import es.uam.llm2model.pipeline.prompt.PromptSection;

/**
 * Generates the prompt to create a model of a metamodel. The format rules come from
 * {@link RepresentationFormat}.
 */
public class PromptGenerator {

    /**
     * Builds the prompt for a metamodel.
     *
     * @param metamodelText   the serialized metamodel
     * @param metamodelFormat the format of the metamodel
     * @param modelFormat     the format of the model to generate
     * @return the prompt
     */
	public static String buildPrompt(String metamodelText, String taskRequirements, RepresentationFormat metamodelFormat, RepresentationFormat modelFormat) {

		PromptBuilder builder = new PromptBuilder();
		
		// SYSTEM
		builder.addBlock(PromptSection.SYSTEM, """
		------------------------------------------------------------
		SYSTEM
		------------------------------------------------------------
		You are an expert in Model-Driven Engineering (MDE) and EMF (Ecore).
		You generate instance models that strictly conform to a given metamodel.
		""".stripIndent());
		
		// TASK
		builder.addBlock(PromptSection.TASK, """
		------------------------------------------------------------
		TASK
		------------------------------------------------------------
		Generate a valid instance model in {{modelFormat}} format.
		
		The generation must satisfy the following requirements:
		
		{{taskRequirements}}
		
		The model MUST strictly conform to the provided metamodel,
		which is expressed in {{metamodelFormat}}.
			""".stripIndent()
			.replace("{{modelFormat}}", modelFormat.getDisplayName())
			.replace("{{taskRequirements}}", taskRequirements)
			.replace("{{metamodelFormat}}", metamodelFormat.getDisplayName())
		);
		
		// GENERAL CONSTRAINTS
		builder.addBlock(PromptSection.CONSTRAINTS, """
			- Ensure the model strictly conforms to the metamodel
			- Do not include explanations, comments, or extra text
			- Do not invent attributes or references not defined
			- Respect multiplicities and types
			- DO NOT wrap the output in Markdown code fences (no ``` or ```xml)
			- The output MUST contain exactly one top-level object (the outermost object, not contained by any other)
			- The top-level object MUST be an instance of a class defined in the metamodel
			- Do NOT invent wrapper elements that are not instances of metamodel classes
			- Return raw {{modelFormat}} only
			""".stripIndent()
			.replace("{{modelFormat}}", modelFormat.getDisplayName())
		);
		
		// INPUT FORMAT INTERPRETATION
		builder.addBlock(PromptSection.CONSTRAINTS, """
			------------------------------------------------------------
			INPUT METAMODEL FORMAT INTERPRETATION
			------------------------------------------------------------
			- Interpret the input metamodel according to the {{metamodelFormat}} format
			- Follow the structure and semantics defined in the metamodel
			{{inputMetamodelRules}}
			""".stripIndent()
			.replace("{{metamodelFormat}}", metamodelFormat.getDisplayName())
			.replace("{{inputMetamodelRules}}", metamodelFormat.getMetamodelRules())
		);
		
		// METAMODEL CONTEXT
		builder.addBlock(PromptSection.CONTEXT, """
			------------------------------------------------------------
			INPUT METAMODEL ({{metamodelFormat}}):
			------------------------------------------------------------
			{{metamodel}}
			""".stripIndent()
			.replace("{{metamodelFormat}}", metamodelFormat.getDisplayName())
			.replace("{{metamodel}}", metamodelText)
		);
		
		// OUTPUT FORMAT RULES
		builder.addBlock(PromptSection.CONSTRAINTS,
				"""
				------------------------------------------------------------
				OUTPUT MODEL FORMAT INTERPRETATION
				------------------------------------------------------------
				""" + 
				modelFormat.getModelRules().stripIndent()
		);

		// ANTI-MIX CONSTRAINTS
		builder.addBlock(PromptSection.CONSTRAINTS, """
			- The input metamodel format ({{metamodelFormat}}) is ONLY for interpretation
			- The output MUST be strictly in {{modelFormat}}
			- Do NOT mix formats
			""".stripIndent()
			.replace("{{modelFormat}}", modelFormat.getDisplayName())
			.replace("{{metamodelFormat}}", metamodelFormat.getDisplayName())
		);
		
		return builder.build();
		}
}