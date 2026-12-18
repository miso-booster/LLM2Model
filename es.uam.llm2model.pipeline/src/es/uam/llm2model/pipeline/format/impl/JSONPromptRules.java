package es.uam.llm2model.pipeline.format.impl;

import es.uam.llm2model.pipeline.format.FormatPromptRules;
import es.uam.llm2model.pipeline.format.RepresentationFormat;

/** Prompt instructions of the {@link RepresentationFormat#JSON} format. */
public class JSONPromptRules implements FormatPromptRules {

        @Override
        public String getMetamodelRules() {
            return """
			You are given a formal specification of an EMF metamodel in JSON.
			
			You must strictly follow the schema definition.
			
			------------------------------------------------------------
			METAMODEL FORMAT (STRICT)
			------------------------------------------------------------
			
			METAMODEL JSON STRUCTURE:
			{
			  "metamodel": {
			    "name": "MetamodelName",
			    "eClasses": [
			      {
			        "name": "ClassName",
				    "superTypes": ["ParentClass"],
				    "abstract": false,
			
			        "attributes": [
			          {
			            "name": "attributeName",
			            "type": "EString"
			          }
			        ],
			
			        "references": [
			          {
			            "name": "referenceName",
			            "type": "TargetClassName",
			
			            "containment": false,
			            "lowerBound": 0,
			            "upperBound": -1,
			
			            "eOpposite": null
			          }
			        ]
			      }
			    ]
			  }
			}
						
			------------------------------------------------------------
			SEMANTIC RULES
			------------------------------------------------------------
			
			- Each eClass defines a TYPE (not an instance)
			- attributes define primitive features of the type
			- references define relationships between EClasses
			- containment=true means ownership (tree structure)
			- upperBound=-1 means unbounded multiplicity
			- eOpposite is optional and can be null
			- superTypes defines inheritance
			- ALL referenced EClasses MUST exist in eClasses list
			- eEnums (present when the metamodel has enumerations) lists each enum with its literals;
			  an attribute whose type is an enum takes exactly one of those literal names
			
			------------------------------------------------------------
			EXAMPLE (REFERENCE ONLY - DO NOT REPEAT IN OUTPUT)
			------------------------------------------------------------
			{
			  "metamodel": {
			    "name": "Library",
			    "eClasses": [
			      {
			        "name": "Library",
			        "abstract": false,
			        "attributes": [
			          {
			            "name": "name",
			            "type": "EString"
			          }
			        ],
			        "references": [
			          {
			            "name": "books",
			            "type": "Book",
			            "containment": true,
			            "lowerBound": 0,
			            "upperBound": -1,
			            "eOpposite": null
			          },
			          {
			            "name": "members",
			            "type": "Member",
			            "containment": true,
			            "lowerBound": 0,
			            "upperBound": -1
			          }
			        ]
			      },
			      {
			        "name": "Book",
			        "abstract": false,
			        "attributes": [
			          {
			            "name": "title",
			            "type": "EString"
			          },
			          {
			            "name": "isbn",
			            "type": "EString"
			          }
			        ],
			        "references": [
			          {
			            "name": "borrowedBy",
			            "type": "Member",
			            "containment": false,
			            "lowerBound": 0,
			            "upperBound": 1
			          }
			        ]
			      },
			      {
			        "name": "Member",
			        "abstract": false,
			        "attributes": [
			          {
			            "name": "name",
			            "type": "EString"
			          }
			        ],
			        "references": [
			          {
			            "name": "borrowedBooks",
			            "type": "Book",
			            "containment": false,
			            "lowerBound": 0,
			            "upperBound": -1
			          }
			        ]
			      }
			    ]
			  }
			}
	        """;
        }

		@Override
		public String getModelRules() {
			return """
			Output ONLY valid JSON.
			
			------------------------------------------------------------
			MODEL OUTPUT FORMAT (STRICT)
			------------------------------------------------------------
			
			Return a JSON object with this structure:
			
			{
			  "instances": [
			    {
			      "id": "string-identifier",
			      "type": "ClassName",
			
			      "attributes": {
			        "attributeName": "value"
			      },
			
			      "references": {
			        "referenceName": <REFERENCE_VALUE>
			      }
			    }
			  ]
			}
			
			------------------------------------------------------------			
			REFERENCE VALUE RULES:
			------------------------------------------------------------

			A reference can be:
			
			1. CONTAINMENT REFERENCE:
			   - represented as an embedded object:
			   {
			     "type": "ClassName",
			     "attributes": {...},
			     "references": {...}
			   }
			
			2. CROSS-REFERENCE:
			   - represented as an ID string:
			   "id_value"
			
			3. MULTI-REFERENCE:
			   - array of containment objects and/or IDs:
			   [
			     { ...object... },
			     "id_value"
			   ]
			
			IMPORTANT:
			- If an object appears inline → it is a containment EObject
			- If a string is used → it refers to an existing EObject id
			- Multi-valued attributes (upperBound -1, "*" or > 1) are ALWAYS arrays of values,
			  even with a single value: "attributeName": ["a", "b"]
			
			-----------------------------------------------------------			
			ID RULES:
			------------------------------------------------------------
			- "id" field identifies the object and MUST be unique
			- IDs are used ONLY for cross-references
			- Any referenced id MUST exist in the instances list
			- No dangling references allowed

			------------------------------------------------------------
			EXAMPLE (REFERENCE ONLY - DO NOT REPEAT IN OUTPUT)
			------------------------------------------------------------
			{
			  "instances": [
			    {
			      "id": "lib1",
			      "type": "Library",
			      "attributes": {
			        "name": "City Library"
			      },
			      "references": {
			        "books": [
			          {
			            "id": "b2",
			            "type": "Book",
			            "attributes": {
			              "title": "Clean Code",
			              "isbn": "9780132350884"
			            },
			            "references": {
			              "borrowedBy": "m4"
			            }
			          },
			          {
			            "id": "b3",
			            "type": "Book",
			            "attributes": {
			              "title": "Design Patterns",
			              "isbn": "9780201633610"
			            },
			            "references": {
			              "borrowedBy": "m4"
			            }
			          }
			        ],
			        "members": [
			          {
			            "id": "m4",
			            "type": "Member",
			            "attributes": {
			              "name": "Alice"
			            },
			            "references": {
			              "borrowedBooks": ["b2", "b3"]
			            }
			          },
			          {
			            "id": "m5",
			            "type": "Member",
			            "attributes": {
			              "name": "Bob"
			            },
			            "references": {
			              "borrowedBooks": []
			            }
			          }
			        ]
			      }
			    }
			  ]
			}
            """;
		}
}
