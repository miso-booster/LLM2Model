package es.uam.llm2model.pipeline.format.impl;

import es.uam.llm2model.pipeline.format.FormatPromptRules;
import es.uam.llm2model.pipeline.format.RepresentationFormat;

/** Prompt instructions of the {@link RepresentationFormat#FLEXMI} format. */
public class FlexmiPromptRules implements FormatPromptRules {

        @Override
        public String getMetamodelRules() {
            return """
			You are given a formal specification of an EMF metamodel as a Flexmi XML model
			of the Ecore metamodel (https://eclipse.org/epsilon/doc/flexmi/).

			You must strictly follow the schema definition.

			------------------------------------------------------------
			METAMODEL FORMAT (STRICT)
			------------------------------------------------------------

			METAMODEL FLEXMI STRUCTURE:
			<?nsuri http://www.eclipse.org/emf/2002/Ecore?>
			<EPackage name="MetamodelName" nsURI="http://example.org/mm" nsPrefix="mm">
			  <EClass name="ClassName" abstract="false" eSuperTypes="ParentClass">
			    <EAttribute name="attributeName" eType="EString" lowerBound="0" upperBound="1"/>
			    <EReference name="referenceName" eType="TargetClassName" containment="false" lowerBound="0" upperBound="-1" eOpposite="oppositeName"/>
			  </EClass>
			  <EEnum name="EnumName">
			    <EEnumLiteral name="LITERAL" value="0"/>
			  </EEnum>
			</EPackage>

			------------------------------------------------------------
			SEMANTIC RULES
			------------------------------------------------------------

			- Each EClass defines a TYPE (not an instance)
			- EAttribute elements define primitive features of the type
			- EReference elements define relationships between EClasses
			- containment="true" means ownership (tree structure)
			- upperBound="-1" means unbounded multiplicity
			- eOpposite is optional and names the opposite reference
			- eSuperTypes defines inheritance (comma-separated class names)
			- abstract="true" classes cannot be instantiated
			- ALL referenced EClasses MUST exist in the EPackage

			------------------------------------------------------------
			EXAMPLE (REFERENCE ONLY - DO NOT REPEAT IN OUTPUT)
			------------------------------------------------------------
			<?nsuri http://www.eclipse.org/emf/2002/Ecore?>
			<EPackage name="Library" nsURI="http://example.org/library" nsPrefix="lib">
			  <EClass name="Library" abstract="false">
			    <EAttribute name="name" eType="EString" lowerBound="0" upperBound="1"/>
			    <EReference name="books" eType="Book" containment="true" lowerBound="0" upperBound="-1"/>
			    <EReference name="members" eType="Member" containment="true" lowerBound="0" upperBound="-1"/>
			  </EClass>
			  <EClass name="Book" abstract="false">
			    <EAttribute name="title" eType="EString" lowerBound="0" upperBound="1"/>
			    <EAttribute name="isbn" eType="EString" lowerBound="0" upperBound="1"/>
			    <EReference name="borrowedBy" eType="Member" containment="false" lowerBound="0" upperBound="1"/>
			  </EClass>
			  <EClass name="Member" abstract="false">
			    <EAttribute name="name" eType="EString" lowerBound="0" upperBound="1"/>
			    <EReference name="borrowedBooks" eType="Book" containment="false" lowerBound="0" upperBound="-1"/>
			  </EClass>
			</EPackage>
			""";
        }

		@Override
		public String getModelRules() {
			return """
			Output ONLY a valid Flexmi XML model (https://eclipse.org/epsilon/doc/flexmi/).

			------------------------------------------------------------
			MODEL OUTPUT FORMAT (STRICT)
			------------------------------------------------------------

			<?nsuri METAMODEL_NS_URI?>
			<RootClassName _id="r1" attributeName="value" referenceName="targetId">
			  <containmentReferenceName _id="c2" attributeName="value"/>
			  <containmentReferenceName>
			    <ConcreteClassName _id="c3" attributeName="value"/>
			  </containmentReferenceName>
			</RootClassName>

			- The first line is <?nsuri ...?> with the exact nsURI of the metamodel
			- The single top-level element is the top-level object; its tag is the exact name of its class

			------------------------------------------------------------
			ATTRIBUTE RULES:
			------------------------------------------------------------
			- Attribute values are XML attributes named exactly as the EAttribute: name="Alice"
			- Multi-valued attributes use comma-separated values: tags="a, b"
			- Booleans are true/false; enum values use the exact literal name

			------------------------------------------------------------
			REFERENCE RULES:
			------------------------------------------------------------

			1. CONTAINMENT REFERENCE (nested element), one of:
			   - <containmentReferenceName _id="x" .../> when the reference type has exactly
			     one concrete class (the object is an instance of that class)
			   - <ConcreteClassName _id="x" .../> when exactly one containment reference of
			     the parent can hold that class
			   - otherwise wrap the objects in an element without attributes:
			     <containmentReferenceName>
			       <ConcreteClassName _id="x" .../>
			     </containmentReferenceName>

			2. CROSS-REFERENCE (non-containment):
			   - an XML attribute named exactly as the reference, whose value is the
			     identifier of the target object: borrowedBy="m4"

			3. MULTI-VALUED CROSS-REFERENCE:
			   - comma-separated identifiers: borrowedBooks="b2, b3"

			IMPORTANT:
			- Never write a containment reference as an XML attribute
			- Never repeat an attribute in the same element
			- Container (opposite) references are set by nesting; do not write them

			------------------------------------------------------------
			ID RULES:
			------------------------------------------------------------
			- Give every object a unique identifier in the "_id" attribute
			- Cross-references use these identifiers
			- Any referenced identifier MUST exist in the model
			- No dangling references allowed

			------------------------------------------------------------
			STRICT SYNTAX RULES:
			------------------------------------------------------------
			- Use the exact, case-sensitive names of classes, attributes, references and enum literals
			- No XML namespaces or prefixes and no DOCTYPE
			- No Flexmi templates, EOL/EGL code, <?include?>, <?import?> or attributes starting with ":"
			- Escape &, <, > and " inside attribute values (&amp; &lt; &gt; &quot;)

			------------------------------------------------------------
			EXAMPLE (REFERENCE ONLY - DO NOT REPEAT IN OUTPUT)
			------------------------------------------------------------
			<?nsuri http://example.org/library?>
			<Library _id="lib1" name="City Library">
			  <books _id="b2" title="Clean Code" isbn="9780132350884" borrowedBy="m4"/>
			  <books _id="b3" title="Design Patterns" isbn="9780201633610" borrowedBy="m4"/>
			  <members _id="m4" name="Alice" borrowedBooks="b2, b3"/>
			  <members _id="m5" name="Bob"/>
			</Library>
			""";
		}
}
