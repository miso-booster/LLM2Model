package es.uam.llm2model.pipeline.format.validator.impl;

import es.uam.llm2model.pipeline.MetamodelPackages;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import es.uam.llm2model.pipeline.format.validator.FormatValidator;

import org.eclipse.emf.ecore.*;

/**
 * Validates JSON instance models against an EMF EPackage.
 */
public class JSONValidator implements FormatValidator {

    private final ObjectMapper mapper;
    private final String formatName;

    public JSONValidator() {
        this(new ObjectMapper(), "JSON");
    }

    /**
     * Uses the given Jackson mapper, so subclasses can read other syntaxes with the same structure
     * (e.g., YAML). Duplicate keys are rejected.
     */
    protected JSONValidator(ObjectMapper mapper, String formatName) {
        this.mapper = mapper.enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
        this.formatName = formatName;
    }

    public void validate(String modelText, EPackage metamodel) {
        try {
            JsonNode root = mapper.readTree(modelText);

            JsonNode instances = root.get("instances");
            if (instances == null || !instances.isArray()) {
                throw new RuntimeException("Missing 'instances' array");
            }

            for (JsonNode node : instances) {
                validateObject(node, metamodel);
            }

        } catch (Exception e) {
            throw new RuntimeException("Error validating " + formatName + " model", e);
        }
    }

    private void validateObject(JsonNode node, EPackage metamodel) {

        // ======================
        // TYPE CHECK
        // ======================
        JsonNode typeNode = node.get("type");
        if (typeNode == null) {
            throw new RuntimeException("Missing 'type' field");
        }

        String typeName = typeNode.asText();

        EClassifier classifier = MetamodelPackages.classifier(metamodel, typeName);
        if (!(classifier instanceof EClass eClass)) {
            throw new RuntimeException("Unknown EClass: " + typeName);
        }

        // ======================
        // ATTRIBUTES
        // ======================
        JsonNode attributesNode = node.get("attributes");
        if (attributesNode != null && attributesNode.isObject()) {
            attributesNode.properties().forEach(entry -> {

                String name = entry.getKey();

                EStructuralFeature feature = eClass.getEStructuralFeature(name);

                if (!(feature instanceof EAttribute)) {
                    throw new RuntimeException(
                        "Invalid attribute '" + name + "' in " + typeName
                    );
                }
            });
        }

        // ======================
        // REFERENCES
        // ======================
        JsonNode refsNode = node.get("references");
        if (refsNode != null && refsNode.isObject()) {

            refsNode.properties().forEach(entry -> {

                String name = entry.getKey();
                JsonNode value = entry.getValue();

                EStructuralFeature feature = eClass.getEStructuralFeature(name);

                if (!(feature instanceof EReference ref)) {
                    throw new RuntimeException(
                        "Invalid reference '" + name + "' in " + typeName
                    );
                }

                if (value.isNull()) return;

                // MANY
                if (ref.isMany()) {

                    if (!value.isArray()) {
                        throw new RuntimeException(
                            "Reference '" + name + "' must be an array"
                        );
                    }

                    for (JsonNode child : value) {
                        if (child.isNull()) continue;
                        validateValue(ref, typeName, child, metamodel);
                    }

                }
                // SINGLE
                else {
                    if (value.isArray()) {
                        throw new RuntimeException(
                            "Reference '" + name + "' of " + typeName + " is single-valued: it must hold one "
                                + (ref.isContainment() ? "embedded object" : "id") + " (or be omitted), but it holds an array"
                        );
                    }
                    validateValue(ref, typeName, value, metamodel);
                }
            });
        }
    }

    /**
     * A containment reference holds embedded objects and a cross-reference holds ids.
     */
    private void validateValue(EReference ref, String typeName, JsonNode value, EPackage metamodel) {
        if (ref.isContainment()) {
            if (!value.isObject()) {
                throw new RuntimeException(
                    "Containment reference '" + ref.getName() + "' of " + typeName
                        + " must hold embedded objects, but it holds " + describe(value)
                );
            }
            validateObject(value, metamodel);
        } else if (!isIdReference(value)) {
            throw new RuntimeException(
                "Reference '" + ref.getName() + "' of " + typeName
                    + " is not a containment: it must hold ids, but it holds " + describe(value)
            );
        }
    }

    private String describe(JsonNode value) {
        if (value.isObject()) return "an embedded object";
        if (isIdReference(value)) return "the id '" + value.asText() + "'";
        String type = value.getNodeType().toString().toLowerCase();
        return ("aeiou".indexOf(type.charAt(0)) >= 0 ? "an " : "a ") + type;
    }

    /**
     * Returns whether a node is an ID used as a cross-reference.
     */
    protected boolean isIdReference(JsonNode node) {
        return node.isTextual();
    }
}