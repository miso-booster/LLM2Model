package es.uam.llm2model.pipeline.format.impl;

import es.uam.llm2model.pipeline.format.FormatPromptRules;
import es.uam.llm2model.pipeline.format.RepresentationFormat;

/** Prompt instructions of the {@link RepresentationFormat#RDF} format. */
public class RDFPromptRules implements FormatPromptRules {

        @Override
        public String getMetamodelRules() {
            return """
			You are given a formal specification of an EMF metamodel in RDF (Turtle syntax),
			described with the Ecore vocabulary (ecore: = http://www.eclipse.org/emf/2002/Ecore#).

			You must strictly follow the schema definition.

			------------------------------------------------------------
			METAMODEL FORMAT (STRICT)
			------------------------------------------------------------

			METAMODEL RDF STRUCTURE:
			@prefix ecore: <http://www.eclipse.org/emf/2002/Ecore#> .
			@prefix mm: <METAMODEL_NS_URI#> .

			mm:ClassName a ecore:EClass ;
			    ecore:abstract false ;
			    ecore:eSuperTypes mm:ParentClass ;
			    ecore:eStructuralFeatures
			        [ a ecore:EAttribute ; ecore:name "attributeName" ; ecore:eType ecore:EString ; ecore:lowerBound 0 ; ecore:upperBound 1 ] ,
			        [ a ecore:EReference ; ecore:name "referenceName" ; ecore:eType mm:TargetClassName ; ecore:containment false ; ecore:lowerBound 0 ; ecore:upperBound -1 ; ecore:eOpposite "oppositeName" ] .

			------------------------------------------------------------
			SEMANTIC RULES
			------------------------------------------------------------

			- Each ecore:EClass defines a TYPE (not an instance)
			- ecore:EAttribute entries define primitive features of the type
			- ecore:EReference entries define relationships between EClasses
			- ecore:containment true means ownership (tree structure)
			- ecore:upperBound -1 means unbounded multiplicity
			- ecore:eOpposite is optional and names the opposite reference
			- ecore:eSuperTypes defines inheritance
			- ecore:abstract true classes cannot be instantiated
			- ALL referenced EClasses MUST exist in the metamodel

			------------------------------------------------------------
			EXAMPLE (REFERENCE ONLY - DO NOT REPEAT IN OUTPUT)
			------------------------------------------------------------
			@prefix rdf: <http://www.w3.org/1999/02/22-rdf-syntax-ns#> .
			@prefix ecore: <http://www.eclipse.org/emf/2002/Ecore#> .
			@prefix lib: <http://example.org/library#> .

			<http://example.org/library> a ecore:EPackage ;
			    ecore:name "Library" ;
			    ecore:nsURI "http://example.org/library" ;
			    ecore:nsPrefix "lib" .

			lib:Library a ecore:EClass ;
			    ecore:abstract false ;
			    ecore:eStructuralFeatures
			        [ a ecore:EAttribute ; ecore:name "name" ; ecore:eType ecore:EString ; ecore:lowerBound 0 ; ecore:upperBound 1 ] ,
			        [ a ecore:EReference ; ecore:name "books" ; ecore:eType lib:Book ; ecore:containment true ; ecore:lowerBound 0 ; ecore:upperBound -1 ] ,
			        [ a ecore:EReference ; ecore:name "members" ; ecore:eType lib:Member ; ecore:containment true ; ecore:lowerBound 0 ; ecore:upperBound -1 ] .

			lib:Book a ecore:EClass ;
			    ecore:abstract false ;
			    ecore:eStructuralFeatures
			        [ a ecore:EAttribute ; ecore:name "title" ; ecore:eType ecore:EString ; ecore:lowerBound 0 ; ecore:upperBound 1 ] ,
			        [ a ecore:EAttribute ; ecore:name "isbn" ; ecore:eType ecore:EString ; ecore:lowerBound 0 ; ecore:upperBound 1 ] ,
			        [ a ecore:EReference ; ecore:name "borrowedBy" ; ecore:eType lib:Member ; ecore:containment false ; ecore:lowerBound 0 ; ecore:upperBound 1 ] .

			lib:Member a ecore:EClass ;
			    ecore:abstract false ;
			    ecore:eStructuralFeatures
			        [ a ecore:EAttribute ; ecore:name "name" ; ecore:eType ecore:EString ; ecore:lowerBound 0 ; ecore:upperBound 1 ] ,
			        [ a ecore:EReference ; ecore:name "borrowedBooks" ; ecore:eType lib:Book ; ecore:containment false ; ecore:lowerBound 0 ; ecore:upperBound -1 ] .
			""";
        }

		@Override
		public String getModelRules() {
			return """
			Output ONLY a valid RDF document in Turtle syntax.

			------------------------------------------------------------
			MODEL OUTPUT FORMAT (STRICT)
			------------------------------------------------------------

			@prefix mm: <METAMODEL_NS_URI#> .
			@prefix : <http://example.org/model#> .

			:instanceId a mm:ClassName ;
			    mm:attributeName "value" ;
			    mm:referenceName :otherInstanceId .

			- Declare the metamodel namespace: its nsURI followed by "#" (any prefix name)
			- Declare a namespace for the instances, e.g. @prefix : <http://example.org/model#> .
			- Every instance is a resource with a unique name (e.g. :c1) and exactly one type:
			  ":c1 a mm:ClassName" with the exact name of a concrete class
			- Properties are named mm:featureName with the exact name of an attribute or reference
			  of the instance's class

			------------------------------------------------------------
			ATTRIBUTE RULES:
			------------------------------------------------------------
			- Attribute values are literals: strings "text", numbers 42 or 1.5, booleans true/false
			- Enum values are string literals with the exact literal name: "LITERAL"
			- Multi-valued attributes use several values: mm:tags "a", "b"

			------------------------------------------------------------
			REFERENCE RULES:
			------------------------------------------------------------

			1. CONTAINMENT REFERENCE:
			   - the container points to each contained instance:
			     :lib1 mm:books :b2, :b3 .
			   - every instance except the top-level object is contained by exactly one container
			   - the containment structure is a single tree; its top-level object is the only instance
			     that is not contained by another one

			2. CROSS-REFERENCE (non-containment):
			   - points to an existing instance: :b2 mm:borrowedBy :m4 .

			3. MULTI-VALUED REFERENCE:
			   - several objects separated by commas: :m4 mm:borrowedBooks :b2, :b3 .

			IMPORTANT:
			- Containment and cross-references use the same syntax; the metamodel says which is which
			- Container (opposite) references are implied by containment; do not write them
			- Every referenced instance MUST be declared with its type
			- Single-valued features have at most one value

			------------------------------------------------------------
			TURTLE SYNTAX RULES:
			------------------------------------------------------------
			- Statements about one instance are separated by ";" and end with "."
			- Escape " and \\ inside strings (\\" and \\\\)
			- No Markdown code fences, comments or extra text

			------------------------------------------------------------
			EXAMPLE (REFERENCE ONLY - DO NOT REPEAT IN OUTPUT)
			------------------------------------------------------------
			@prefix lib: <http://example.org/library#> .
			@prefix : <http://example.org/model#> .

			:lib1 a lib:Library ;
			    lib:name "City Library" ;
			    lib:books :b2, :b3 ;
			    lib:members :m4, :m5 .

			:b2 a lib:Book ;
			    lib:title "Clean Code" ;
			    lib:isbn "9780132350884" ;
			    lib:borrowedBy :m4 .

			:b3 a lib:Book ;
			    lib:title "Design Patterns" ;
			    lib:isbn "9780201633610" ;
			    lib:borrowedBy :m4 .

			:m4 a lib:Member ;
			    lib:name "Alice" ;
			    lib:borrowedBooks :b2, :b3 .

			:m5 a lib:Member ;
			    lib:name "Bob" .
			""";
		}
}
