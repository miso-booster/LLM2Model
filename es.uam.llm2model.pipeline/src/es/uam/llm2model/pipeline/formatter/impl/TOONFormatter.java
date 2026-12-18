package es.uam.llm2model.pipeline.formatter.impl;

import es.uam.llm2model.pipeline.MetamodelPackages;

import java.util.Map;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EStructuralFeature;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import es.uam.llm2model.pipeline.format.RepresentationFormat;
import es.uam.llm2model.pipeline.format.ToonSupport;
import es.uam.llm2model.pipeline.formatter.Formatter;

/**
 * Serializes a metamodel to TOON with the structure of {@link JSONFormatter}, plus a "container" field
 * in every reference that is true for the opposite of a containment.
 */
public class TOONFormatter implements Formatter {

    private final JSONFormatter jsonFormatter = new JSONFormatter();
    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public String format(EPackage metamodel) {
        try {
            JsonNode json = mapper.readTree(jsonFormatter.format(metamodel));
            for (JsonNode eClassNode : json.path("metamodel").path("eClasses")) {
                EClass eClass = (EClass) MetamodelPackages.classifier(metamodel, eClassNode.path("name").asText());
                ArrayNode references = (ArrayNode) eClassNode.path("references");
                for (int i = 0; i < references.size(); i++) {
                    references.set(i, withContainer(eClass, (ObjectNode) references.get(i)));
                }
            }
            return ToonSupport.fromJson(mapper.writeValueAsString(json));
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Error serializing metamodel to TOON", e);
        }
    }

    /** Copy of a reference node with "container" inserted after "containment". */
    private ObjectNode withContainer(EClass eClass, ObjectNode reference) {
        EStructuralFeature feature = eClass.getEStructuralFeature(reference.path("name").asText());
        boolean container = feature instanceof org.eclipse.emf.ecore.EReference ref && ref.isContainer();
        ObjectNode copy = mapper.createObjectNode();
        for (Map.Entry<String, JsonNode> field : reference.properties()) {
            copy.set(field.getKey(), field.getValue());
            if (field.getKey().equals("containment")) copy.put("container", container);
        }
        return copy;
    }

    @Override
    public RepresentationFormat getFormat() {
        return RepresentationFormat.TOON;
    }
}
