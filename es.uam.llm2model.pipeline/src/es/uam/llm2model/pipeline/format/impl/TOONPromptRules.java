package es.uam.llm2model.pipeline.format.impl;

import es.uam.llm2model.pipeline.format.FormatPromptRules;
import es.uam.llm2model.pipeline.format.RepresentationFormat;

/** Prompt instructions of the {@link RepresentationFormat#TOON} format. */
public class TOONPromptRules implements FormatPromptRules {

		@Override
		public String getMetamodelRules() {
		    return """
		        You are given an EMF (Ecore) metamodel serialized in TOON
		        (Token-Oriented Object Notation, https://toonformat.dev/).
		
		        TOON represents the JSON data model using indentation,
		        explicit array lengths, and optional tabular encoding.
		
		        Interpret the metamodel exactly as specified.
		        Do not invent, rename, or ignore EClasses or structural features.
		
		        ------------------------------------------------------------
		        TOON SYNTAX
		        ------------------------------------------------------------
		
		        - key: value               -> primitive field
		        - key:                     -> nested object
		        - key[N]: a,b,c            -> array of N primitive values
		        - key[N]:                  -> array of N non-tabular items
		        - key[N]{f1,f2}:           -> array of N uniform objects
		        - key[N]{f1,obj{a,b}}:     -> tabular array with nested fields
		        - key: []                  -> empty array
		
		        - Use 2-space indentation.
		        - Array lengths [N] must match the actual number of items.
		        - Tabular rows follow the field order declared in the header.
		        - Each tabular row must have the declared number of values.
		        - A key must not appear more than once in the same object.
		        - null represents a missing value, not the string "null".
		        - true and false are boolean values.
		
		        ------------------------------------------------------------
		        METAMODEL STRUCTURE
		        ------------------------------------------------------------
		
		        The metamodel is represented by:
		
		        metamodel:
		          name: MetamodelName
		          nsURI: NamespaceURI
		          nsPrefix: NamespacePrefix
		          eClasses[N]:
		            - name: ClassName
		              abstract: false
		              superTypes: []
		              attributes[N]{name,type,lowerBound,upperBound}:
		                attributeName,EString,0,1
		              references[N]{name,type,containment,container,lowerBound,upperBound,eOpposite}:
		                referenceName,TargetClass,false,false,0,*,null
		
		        The structure above illustrates the schema.
		        The actual number of classes, attributes, references,
		        and supertypes depends on the input metamodel.
		
		        Empty collections are represented using key: [].
		        When a class has supertypes they are listed as superTypes[N]: Parent1,Parent2.
		        When the metamodel has enumerations, eEnums lists each enum with its literals;
		        an attribute whose type is an enum takes exactly one of those literal names.
		
		        ------------------------------------------------------------
		        ECORE SEMANTICS
		        ------------------------------------------------------------
		
		        ECLASSES:
		        - Each EClass defines a type, NOT an instance.
		        - abstract: true means the class cannot be instantiated.
		        - A concrete subclass of an abstract EClass can be instantiated.
		        - superTypes lists direct superclass names.
		        - Subclasses inherit attributes and references.
		        - Inherited features must be considered when creating instances.
		
		        ATTRIBUTES:
		        - Attributes represent values, not EObject relationships.
		        - type identifies the attribute's Ecore data type.
		        - lowerBound defines the minimum number of values.
		        - upperBound defines the maximum number of values.
		        - A value of * means unlimited multiplicity.
		        - A single-valued attribute has upperBound = 1.
		        - A multi-valued attribute has upperBound > 1 or *.
		
		        REFERENCES:
		        - References represent relationships between EObjects.
		        - type identifies the target EClass.
		        - Reference targets may be instances of compatible subclasses.
		        - lowerBound and upperBound specify reference multiplicity.
		        - eOpposite identifies the inverse reference, if defined.
		        - eOpposite: null means no opposite reference is declared.
		
		        REFERENCE CATEGORIES:
		
		        1. CONTAINMENT REFERENCES:
		           - containment: true
		           - container: false
		           - Define structural ownership.
		           - Their target objects belong to the containment tree.
		
		        2. CONTAINER REFERENCES:
		           - containment: false
		           - container: true
		           - Represent the inverse of a containment reference.
		           - Are automatically established by EMF containment.
		           - MUST NOT be explicitly generated.
		
		        3. CROSS-REFERENCES:
		           - containment: false
		           - container: false
		           - Represent explicit non-containment relationships.
		           - MUST reference existing, type-compatible EObjects.
		           - Two cross-references that are opposites (eOpposite) hold
		             the same link at both ends.
		
		        CONTAINMENT:
		        - An EObject can have at most one container.
		        - Containment must not introduce cycles.
		        - A containment reference owns its target EObjects.
		        - A container reference is the opposite of a containment
		          reference and is automatically maintained by EMF.
		        - Containment and container references are structural
		          and are not cross-references.
		
		        MULTIPLICITY:
		        - lowerBound = 0 means optional.
		        - lowerBound >= 1 means at least that many values are required.
		        - upperBound = 1 means at most one value.
		        - upperBound > 1 means at most that many values.
		        - upperBound = * means unlimited multiplicity.
		        - Multiplicity limits must be respected.
		
		        ------------------------------------------------------------
		        EXAMPLE (INTERPRETATION ONLY - DO NOT REPRODUCE)
		        ------------------------------------------------------------
		
		        metamodel:
		          name: Library
		          nsURI: "http://example.org/library"
		          nsPrefix: lib
		          eClasses[3]:
		            - name: Library
		              abstract: false
		              superTypes: []
		              attributes[1]{name,type,lowerBound,upperBound}:
		                name,EString,0,1
		              references[2]{name,type,containment,container,lowerBound,upperBound,eOpposite}:
		                books,Book,true,false,0,*,null
		                members,Member,true,false,0,*,null
		            - name: Book
		              abstract: false
		              superTypes: []
		              attributes[2]{name,type,lowerBound,upperBound}:
		                title,EString,0,1
		                isbn,EString,0,1
		              references[1]{name,type,containment,container,lowerBound,upperBound,eOpposite}:
		                borrowedBy,Member,false,false,0,1,null
		            - name: Member
		              abstract: false
		              superTypes: []
		              attributes[1]{name,type,lowerBound,upperBound}:
		                name,EString,0,1
		              references[1]{name,type,containment,container,lowerBound,upperBound,eOpposite}:
		                borrowedBooks,Book,false,false,0,*,null
		
		        ------------------------------------------------------------
		        INTERPRETATION REQUIREMENTS
		        ------------------------------------------------------------
		
		        - Use the actual input metamodel, not the example.
		        - Only instantiate concrete EClasses.
		        - Respect inheritance and inherited structural features.
		        - Respect attribute types and multiplicities.
		        - Respect reference target types and multiplicities.
		        - Distinguish containment, container, and cross-references.
		        - Never explicitly assign container references.
		        - Do not treat EClass definitions as EObject instances.
		        - Do not invent additional structural features.
		        - Use this metamodel as the authoritative structural schema.
		        """;
		}


		@Override
		public String getModelRules() {
			return """
			Output ONLY valid TOON (Token-Oriented Object Notation).

			------------------------------------------------------------
			MODEL OUTPUT FORMAT (STRICT)
			------------------------------------------------------------

			Return a TOON document with this structure
			(the same data model as the equivalent JSON):

			instances[1]:
			  - id: string-identifier
			    type: ClassName
			    attributes:
			      attributeName: value
			    references:
			      referenceName: <REFERENCE_VALUE>

			- instances contains exactly ONE object: the top-level object. Every other object is nested
			  inside it through containment references (never as another item of instances).

			------------------------------------------------------------
			REFERENCE VALUE RULES:
			------------------------------------------------------------

			A reference can be:

			1. CONTAINMENT REFERENCE:
			   - represented as an embedded object:
			     referenceName:
			       type: ClassName
			       attributes: ...
			       references: ...

			2. SINGLE-VALUED CROSS-REFERENCE (upperBound 1):
			   - represented as an ID string:
			     referenceName: id_value

			3. MULTI-REFERENCE:
			   - array of containment objects:
			     referenceName[N]:
			       - type: ClassName
			         attributes: ...
			   - or array of IDs:
			     referenceName[N]: id1,id2
			   - or a tabular array, ONLY when all objects have exactly the same fields (also inside
			     attributes and references) and every one of those values is a primitive (id, string,
			     number, true/false); objects with lists, empty lists or contained objects of their
			     own MUST use the "- " list form above:
			     referenceName[N]{id,type,attributes{name}}:
			       e1,ClassName,Alice

			IMPORTANT:
			- If an object appears inline → it is a containment EObject
			- If a string is used → it refers to an existing EObject id

			------------------------------------------------------------
			TOON SYNTAX RULES:
			------------------------------------------------------------
			- Indent with exactly 2 spaces per level (never tabs); every nested level adds exactly
			  2 spaces, however deep the containment tree is
			- The "- " of every item is indented exactly 2 spaces deeper than its array key line,
			  and ALL items of the same array start at the same column
			- In a list item, the first field goes on the "- " line and the other fields of that
			  item are aligned with it (2 spaces deeper than the "-")
			- After a deeply nested item, the next item of an outer array goes back to the
			  column of that outer array's first "- ":
			    children[2]:
			      - id: a
			        type: ClassName
			        references:
			          children[1]:
			            - id: b
			              type: ClassName
			      - id: c
			        type: ClassName
			- [N] MUST equal the exact number of items or rows that follow
			- In tabular arrays, every row MUST have one value per header field, in order
			- Each key MUST appear at most ONCE in the same object. Put ALL values of a
			  multi-valued reference in a single array whose [N] is the total number of values;
			  never write the same reference key twice in one object (e.g., two items[...] blocks)
			- Every object has at most ONE attributes block and ONE references block; all of its
			  containment arrays and cross-references go inside that single references block,
			  at the indentation of that object (not of the object containing it, nor of the
			  objects it contains)
			- [N] is written BEFORE the items, so decide the complete containment tree (how many
			  objects each array holds) before writing the output. The output is final as written:
			  never reopen an array or an object later to add more items or fields, and never write
			  key[0]: followed by items
			- Multi-valued references (upperBound * or > 1) are ALWAYS arrays, even with a single
			  value: key[1]: id (never key: id)
			- Empty multi-valued references are written as: key: []
			- Multi-valued attributes (upperBound * or > 1) are ALWAYS arrays of primitive values,
			  even with a single value: key[2]: a,b or key[1]: a (never key: a)
			- Single-valued references (upperBound 1) take exactly one id or one embedded object;
			  if they have no value, omit the key (never write key: [] for them)
			- Quote strings with double quotes if they are empty, look like numbers or
			  true/false/null, start with "-" or "#", or contain : , " \\ [ ] { } or leading/trailing spaces

			------------------------------------------------------------
			ID RULES:
			------------------------------------------------------------
			- "id" field identifies the object and MUST be unique
			- IDs are used ONLY for cross-references
			- Any referenced id MUST exist in the instances list
			- No dangling references allowed

			------------------------------------------------------------
			EXAMPLE (REFERENCE ONLY - DO NOT REPEAT IN OUTPUT)
			------------------------------------------------------------
			instances[1]:
			  - id: lib1
			    type: Library
			    attributes:
			      name: City Library
			    references:
			      books[2]{id,type,attributes{title,isbn},references{borrowedBy}}:
			        b2,Book,Clean Code,"9780132350884",m4
			        b3,Book,Design Patterns,"9780201633610",m4
			      members[2]:
			        - id: m4
			          type: Member
			          attributes:
			            name: Alice
			          references:
			            borrowedBooks[2]: b2,b3
			        - id: m5
			          type: Member
			          attributes:
			            name: Bob
			          references:
			            borrowedBooks: []
			""";
		}
}
