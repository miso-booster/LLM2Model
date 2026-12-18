package es.uam.llm2model.pipeline.extractor.impl;

import es.uam.llm2model.pipeline.MetamodelPackages;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EDataType;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import es.uam.llm2model.pipeline.extractor.AttributeValues;
import es.uam.llm2model.pipeline.extractor.Extractor;
import es.uam.llm2model.pipeline.format.RepresentationFormat;

/**
 * Extracts an EMF model from its JSON representation:
 * <pre>
 * { "instances": [ { "id": "obj1", "type": "EClassName", "attributes": {}, "references": {} } ] }
 * </pre>
 * Containment references are nested objects and cross references use object IDs.
 */
public class JSONExtractor implements Extractor {

    private final ObjectMapper mapper;

    public JSONExtractor() {
        this(new ObjectMapper());
    }

    /**
     * Uses the given Jackson mapper, so subclasses can read other syntaxes with the same structure
     * (e.g., YAML). Duplicate keys are rejected.
     */
    protected JSONExtractor(ObjectMapper mapper) {
        this.mapper = mapper.enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    }

    /**
     * Global object registry for ID-based reference resolution.
     */
    private final Map<String, EObject> idMap = new HashMap<>();

    /**
     * Deferred non-containment references.
     */
    private final List<PendingReference> pendingReferences = new ArrayList<>();

    /**
     * Helper structure for deferred references.
     */
    private static class PendingReference {

        EObject source;
        EReference reference;
        JsonNode value;

        PendingReference(
                EObject source,
                EReference reference,
                JsonNode value) {

            this.source = source;
            this.reference = reference;
            this.value = value;
        }
    }

    @Override
    public EObject extract(String jsonText, EPackage metamodel) {
    	    this.idMap.clear();
    	    this.pendingReferences.clear();
        try {

            JsonNode root = mapper.readTree(jsonText);

            JsonNode instances = root.get("instances");

            if (instances == null || !instances.isArray()) {
                throw new RuntimeException(
                    "Missing 'instances' array in " + getFormat().getDisplayName() + " output"
                );
            }

            EObject rootObject = null;
            List<String> others = new ArrayList<>();

            // =====================================
            // FIRST PASS:
            // Create all objects + containment tree
            // =====================================
            for (JsonNode node : instances) {

                EObject obj = parseObject(node, metamodel);

                if (rootObject == null) {
                    rootObject = obj;
                } else {
                    // only the first one is the model: the others would be dropped silently
                    others.add(node.path("id").asText(obj.eClass().getName()));
                }
            }

            if (!others.isEmpty()) {
                throw MetamodelPackages.notContained(rootObject, others);
            }

            // =====================================
            // SECOND PASS:
            // Resolve cross references
            // =====================================
            resolvePendingReferences();

            return rootObject;

        } catch (Exception e) {

            throw new RuntimeException(
                "Error parsing " + getFormat().getDisplayName() + " EMF model",
                e
            );
        }
    }

    /**
     * Parses a JSON EObject recursively.
     */
    private EObject parseObject(
            JsonNode node,
            EPackage metamodel) {

        // ======================
        // TYPE
        // ======================
        JsonNode typeNode = node.get("type");

        if (typeNode == null) {
            throw new RuntimeException(
                "Missing 'type' field in object: " + node
            );
        }

        String typeName = typeNode.asText();

        EClassifier classifier =
            MetamodelPackages.classifier(metamodel, typeName);

        if (!(classifier instanceof EClass eClass)) {
            throw new RuntimeException(
                "Unknown EClass: " + typeName
            );
        }

        EObject obj =
            MetamodelPackages.create(eClass);

        // ======================
        // ID REGISTRATION
        // ======================
        JsonNode idNode = node.get("id");

        if (idNode != null && !idNode.isNull()) {

            String id = idNode.asText();

            idMap.put(id, obj);
        }

        // ======================
        // ATTRIBUTES
        // ======================
        JsonNode attributes = node.get("attributes");

        if (attributes != null && attributes.isObject()) {

            attributes.properties().forEach(entry -> {

                String featureName = entry.getKey();
                JsonNode valueNode = entry.getValue();

                EStructuralFeature feature =
                    eClass.getEStructuralFeature(featureName);

                if (!(feature instanceof EAttribute attr)) {
                    return;
                }

                MetamodelPackages.checkSettable(attr, eClass);

                // Multi-valued attributes take a list or a single value (a list of one)
                if (attr.isMany()) {

                    @SuppressWarnings("unchecked")
                    List<Object> values =
                        (List<Object>) obj.eGet(attr);

                    if (valueNode.isArray()) {
                        for (JsonNode item : valueNode) {
                            if (!item.isNull()) {
                                values.add(convertValue(attr, item));
                            }
                        }
                    } else if (!valueNode.isNull()) {
                        values.add(convertValue(attr, valueNode));
                    }
                    return;
                }

                Object value =
                    convertValue(attr, valueNode);

                obj.eSet(attr, value);
            });
        }

        // ======================
        // REFERENCES
        // ======================
        JsonNode references = node.get("references");

        if (references != null && references.isObject()) {

            references.properties().forEach(entry -> {

                String featureName = entry.getKey();
                JsonNode valueNode = entry.getValue();

                EStructuralFeature feature =
                    eClass.getEStructuralFeature(featureName);

                if (!(feature instanceof EReference ref)) {
                    return;
                }

                MetamodelPackages.checkSettable(ref, eClass);

                if (valueNode == null || valueNode.isNull()) {
                    return;
                }

                // =====================================
                // CONTAINMENT REFERENCES
                // Parse immediately
                // =====================================
                if (ref.isContainment()) {

                    handleContainment(
                        obj,
                        ref,
                        valueNode,
                        metamodel
                    );
                }

                // =====================================
                // NON-CONTAINMENT REFERENCES
                // Resolve later
                // =====================================
                else {

                    pendingReferences.add(
                        new PendingReference(
                            obj,
                            ref,
                            valueNode
                        )
                    );
                }
            });
        }

        return obj;
    }

    /**
     * Handles containment references recursively.
     */
    @SuppressWarnings("unchecked")
    private void handleContainment(
            EObject source,
            EReference reference,
            JsonNode valueNode,
            EPackage metamodel) {

        // MANY
        if (reference.isMany()) {

            List<EObject> list =
                (List<EObject>) source.eGet(reference);

            for (JsonNode child : valueNode) {

                if (child.isNull()) continue;

                EObject childObj =
                    parseContained(source, reference, child, metamodel);

                MetamodelPackages.checkReferenceType(source, reference, childObj);
                list.add(childObj);
            }
        }

        // SINGLE
        else {

            EObject childObj =
                parseContained(source, reference, valueNode, metamodel);

            MetamodelPackages.checkReferenceType(source, reference, childObj);
            source.eSet(reference, childObj);
        }
    }

    /**
     * Parses an object of a containment reference, which must be embedded (not an id).
     */
    private EObject parseContained(
            EObject source,
            EReference reference,
            JsonNode node,
            EPackage metamodel) {

        if (!node.isObject()) {
            throw new RuntimeException(
                "Containment reference '" + reference.getName() + "' of " + source.eClass().getName()
                    + " must hold embedded objects, but it holds " + node
            );
        }

        return parseObject(node, metamodel);
    }

    /**
     * Resolves all deferred cross references.
     */
    private void resolvePendingReferences() {

        for (PendingReference pending : pendingReferences) {

            EObject source = pending.source;
            EReference reference = pending.reference;
            JsonNode valueNode = pending.value;

            // MANY
            if (reference.isMany()) {

                for (JsonNode child : valueNode) {

                    if (child.isNull()) continue;

                    MetamodelPackages.setReference(source, reference,
                        resolveReference(source, reference, child));
                }
            }

            // SINGLE
            else {

                MetamodelPackages.setReference(source, reference,
                    resolveReference(source, reference, valueNode));
            }
        }
    }

    /**
     * Resolves a cross-reference by ID (an embedded object is only valid in a containment).
     */
    private EObject resolveReference(EObject source, EReference reference, JsonNode node) {

        if (!isIdReference(node)) {
            throw new RuntimeException(
                "Reference '" + reference.getName() + "' of " + source.eClass().getName()
                    + " is not a containment: it must hold ids, but it holds " + node
            );
        }

        String id = node.asText();

        EObject target = idMap.get(id);

        if (target == null) {
            throw new RuntimeException(
                "Unresolved reference ID: " + id
            );
        }

        return target;
    }

    /**
     * Returns whether a node is an ID used as a cross-reference.
     */
    protected boolean isIdReference(JsonNode node) {
        return node.isTextual();
    }

    /**
     * Converts JSON primitive values into EMF-compatible values.
     */
    private Object convertValue(
            EAttribute attr,
            JsonNode node) {

        EDataType type =
            attr.getEAttributeType();

        return switch (type.getName()) {

            case "EString" ->
                node.asText();

            case "EInt" ->
                node.asInt();

            case "EBoolean" ->
                node.asBoolean();

            case "EDouble" ->
                node.asDouble();

            case "EFloat" ->
                (float) node.asDouble();

            case "ELong" ->
                node.asLong();

            // Enums, XMLType types (Int, Boolean...) and any other data type
            default ->
                AttributeValues.fromString(type, node.asText());
        };
    }

    @Override
    public RepresentationFormat getFormat() {
        return RepresentationFormat.JSON;
    }
}