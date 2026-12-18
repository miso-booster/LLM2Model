package es.uam.llm2model.pipeline.format.impl;

import es.uam.llm2model.pipeline.format.FormatPromptRules;
import es.uam.llm2model.pipeline.format.RepresentationFormat;

/**
 * Prompt instructions of the {@link RepresentationFormat#JAVA} format.
 */
public class JavaPromptRules implements FormatPromptRules {

		@Override
		public String getMetamodelRules() {
			return """
				   - The input describes an EMF EPackage.
				   - Use every EClass, EAttribute and EReference name exactly as provided.
				   - Do not assume that generated Java interfaces, factories or implementation classes exist.
				   - Respect abstract classes, inheritance, data types, multiplicities and containment.
					""";
		}

		@Override
		public String getModelRules() {
			return """
				   Output only valid Java source code. Do not use Markdown code fences or explanations.
				   The source must be in the default package and contain exactly one public class named ModelGen.
				   ModelGen must declare this method: public static Resource genModel(EPackage metamodel).
				   Import EPackage from org.eclipse.emf.ecore and Resource from org.eclipse.emf.ecore.resource.
				   Use only the reflective EMF API; do not reference generated metamodel Java classes.
				   Obtain each EClass with metamodel.getEClassifier("ClassName") and cast it to EClass.
				   Do not instantiate abstract EClasses.
				   Create each EObject with metamodel.getEFactoryInstance().create(eClass).
				   Obtain each feature with eClass.getEStructuralFeature("featureName").
				   Assign single-valued features with EObject.eSet(feature, value).
				   For multi-valued features, add values to the EList returned by EObject.eGet(feature).
				   Respect attribute types, inheritance, multiplicities, reference target types and containment.
				   Prefer compact, data-driven code whenever model elements follow a repeated pattern.
				   In particular, store repeated EObjects in arrays or lists and use loops to create them and set
				   patterned attribute values. Represent repeated containment and cross-reference assignments as
				   arrays or lists of source/target indices and process those relationships with loops.
				   Use small helper methods when they remove substantial repetition.
				   Do not emit long unrolled sequences of nearly identical create, eSet or EList.add statements.
				   Use explicit statements when elements are genuinely irregular or a loop would obscure their meaning.
				   Create an in-memory Resource, add exactly one top-level object to resource.getContents(),
				   ensure every other generated EObject is reachable from that top-level object through containment, and return the Resource.
					""";
		}
}
