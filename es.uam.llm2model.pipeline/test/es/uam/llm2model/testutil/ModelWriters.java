package es.uam.llm2model.testutil;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import es.uam.llm2model.pipeline.format.RdfSupport;

/** Serializers of an EMF model to the model formats, following the rules of each format's prompt. */
public final class ModelWriters {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ModelWriters() {
    }

    /** Ids o0, o1, ... in containment order. */
    private static Map<EObject, String> ids(EObject root) {
        Map<EObject, String> ids = new HashMap<>();
        ids.put(root, "o0");
        root.eAllContents().forEachRemaining(o -> ids.put(o, "o" + ids.size()));
        return ids;
    }

    /** The root package of the object's metamodel (its class may be in a subpackage). */
    private static EPackage metamodelOf(EObject o) {
        EPackage p = o.eClass().getEPackage();
        while (p.getESuperPackage() != null) p = p.getESuperPackage();
        return p;
    }

    @SuppressWarnings("unchecked")
    private static List<EObject> values(EObject o, EReference ref) {
        return ref.isMany() ? (List<EObject>) o.eGet(ref) : List.of((EObject) o.eGet(ref));
    }

    // ==========================
    // JSON (also the data model of JSON Compact, YAML and TOON)
    // ==========================

    /** The {"instances": [root]} document of the JSON prompt. */
    public static ObjectNode toJsonTree(EObject root) {
        Map<EObject, String> ids = ids(root);
        ObjectNode document = MAPPER.createObjectNode();
        document.putArray("instances").add(jsonObject(root, ids));
        return document;
    }

    public static String toJson(EObject root) {
        try {
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(toJsonTree(root));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ObjectNode jsonObject(EObject o, Map<EObject, String> ids) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("id", ids.get(o));
        node.put("type", o.eClass().getName());
        ObjectNode attributes = node.putObject("attributes");
        for (EAttribute a : o.eClass().getEAllAttributes()) {
            if (!o.eIsSet(a)) continue;
            if (a.isMany()) {
                ArrayNode array = attributes.putArray(a.getName());
                for (Object value : (List<?>) o.eGet(a)) array.add(jsonValue(a, value));
                continue;
            }
            attributes.set(a.getName(), jsonValue(a, o.eGet(a)));
        }
        ObjectNode references = node.putObject("references");
        for (EReference ref : o.eClass().getEAllReferences()) {
            if (ref.isContainer() || !o.eIsSet(ref)) continue;
            if (ref.isMany()) {
                ArrayNode array = references.putArray(ref.getName());
                for (EObject v : values(o, ref)) {
                    if (ref.isContainment()) array.add(jsonObject(v, ids));
                    else array.add(ids.get(v));
                }
            } else {
                EObject v = (EObject) o.eGet(ref);
                if (ref.isContainment()) references.set(ref.getName(), jsonObject(v, ids));
                else references.put(ref.getName(), ids.get(v));
            }
        }
        return node;
    }

    private static JsonNode jsonValue(EAttribute a, Object value) {
        if (value instanceof Integer i) return MAPPER.getNodeFactory().numberNode(i);
        if (value instanceof Boolean b) return MAPPER.getNodeFactory().booleanNode(b);
        if (value instanceof Double d) return MAPPER.getNodeFactory().numberNode(d);
        return MAPPER.getNodeFactory().textNode(EcoreUtil.convertToString(a.getEAttributeType(), value));
    }

    // ==========================
    // XML / XMI
    // ==========================

    public static String toXmi(EObject root) {
        Resource resource = new XMIResourceImpl(URI.createURI("model.xmi"));
        resource.getContents().add(root);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            resource.save(out, Map.of());
            return out.toString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } finally {
            resource.getContents().remove(root);
        }
    }

    // ==========================
    // Flexmi
    // ==========================

    /**
     * Strict Flexmi with _id identifiers.
     *
     * @param preferClassTags whether to use the class name as tag of contained objects when unambiguous
     */
    public static String toFlexmi(EObject root, boolean preferClassTags) {
        Map<EObject, String> ids = ids(root);
        StringBuilder sb = new StringBuilder("<?nsuri " + metamodelOf(root).getNsURI() + "?>\n");
        flexmiElement(sb, root, root.eClass().getName(), ids, preferClassTags, 0);
        return sb.toString();
    }

    private static void flexmiElement(StringBuilder sb, EObject o, String tag, Map<EObject, String> ids, boolean preferClassTags, int depth) {
        String indent = "  ".repeat(depth);
        sb.append(indent).append('<').append(tag).append(" _id=\"").append(ids.get(o)).append('"');
        EClass c = o.eClass();
        for (EAttribute a : c.getEAllAttributes()) {
            if (!o.eIsSet(a)) continue;
            String value = a.isMany() ? ((List<?>) o.eGet(a)).stream().map(String::valueOf).collect(Collectors.joining(", ")) : String.valueOf(o.eGet(a));
            sb.append(' ').append(a.getName()).append("=\"").append(xml(value)).append('"');
        }
        for (EReference ref : c.getEAllReferences()) {
            if (ref.isContainment() || ref.isContainer() || !o.eIsSet(ref)) continue;
            sb.append(' ').append(ref.getName()).append("=\"")
                .append(values(o, ref).stream().map(ids::get).collect(Collectors.joining(", "))).append('"');
        }
        List<String> children = new ArrayList<>();
        for (EReference ref : c.getEAllContainments()) {
            if (!o.eIsSet(ref)) continue;
            List<EClass> refTypes = GenericModel.concreteSubtypes(metamodelOf(o), ref.getEReferenceType());
            for (EObject v : values(o, ref)) {
                StringBuilder child = new StringBuilder();
                long holders = c.getEAllContainments().stream().filter(r -> r.getEReferenceType().isInstance(v)).count();
                // Flexmi does not match map entry classes (e.g. Ecore's EStringToStringMapEntry) by class name
                boolean mapEntry = v.eClass().getInstanceClassName() != null;
                if (preferClassTags && holders == 1 && !mapEntry) flexmiElement(child, v, v.eClass().getName(), ids, preferClassTags, depth + 1);
                else if (refTypes.size() == 1) flexmiElement(child, v, ref.getName(), ids, preferClassTags, depth + 1);
                else if (holders == 1) flexmiElement(child, v, v.eClass().getName(), ids, preferClassTags, depth + 1);
                else {
                    child.append(indent).append("  <").append(ref.getName()).append(">\n");
                    flexmiElement(child, v, v.eClass().getName(), ids, preferClassTags, depth + 2);
                    child.append(indent).append("  </").append(ref.getName()).append(">\n");
                }
                children.add(child.toString());
            }
        }
        if (children.isEmpty()) {
            sb.append("/>\n");
            return;
        }
        sb.append(">\n");
        children.forEach(sb::append);
        sb.append(indent).append("</").append(tag).append(">\n");
    }

    private static String xml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    // ==========================
    // RDF (Turtle)
    // ==========================

    /**
     * Turtle following the RDF prompt.
     *
     * @param nativeStyle whether to use native numbers and booleans, and nested blank nodes for contained
     *                    objects that are not referenced
     */
    public static String toTurtle(EObject root, boolean nativeStyle) {
        EPackage p = metamodelOf(root);
        List<EObject> all = new ArrayList<>(List.of(root));
        root.eAllContents().forEachRemaining(all::add);
        Set<EObject> referenced = new HashSet<>();
        for (EObject o : all) {
            for (EReference r : o.eClass().getEAllReferences()) {
                if (!r.isContainment() && !r.isContainer() && o.eIsSet(r)) referenced.addAll(values(o, r));
            }
        }
        Map<EObject, String> ids = new HashMap<>();
        for (EObject o : all) ids.put(o, ":o" + ids.size());
        StringBuilder sb = new StringBuilder("@prefix mm: <" + RdfSupport.namespace(p) + "> .\n@prefix : <http://example.org/model#> .\n\n");
        for (EObject o : all) {
            boolean inline = nativeStyle && o != root && !referenced.contains(o);
            if (!inline) sb.append(ids.get(o)).append(' ').append(turtleBody(o, ids, referenced, nativeStyle, "    ")).append(" .\n\n");
        }
        return sb.toString();
    }

    private static String turtleBody(EObject o, Map<EObject, String> ids, Set<EObject> referenced, boolean nativeStyle, String indent) {
        List<String> properties = new ArrayList<>();
        properties.add("a mm:" + o.eClass().getName());
        for (EAttribute a : o.eClass().getEAllAttributes()) {
            if (!o.eIsSet(a)) continue;
            List<?> vs = a.isMany() ? (List<?>) o.eGet(a) : List.of(o.eGet(a));
            properties.add("mm:" + a.getName() + " " + vs.stream().map(v -> literal(a, v, nativeStyle)).collect(Collectors.joining(", ")));
        }
        for (EReference r : o.eClass().getEAllReferences()) {
            if (r.isContainer() || !o.eIsSet(r)) continue;
            List<String> targets = new ArrayList<>();
            for (EObject t : values(o, r)) {
                boolean inline = nativeStyle && r.isContainment() && !referenced.contains(t);
                targets.add(inline ? "[ " + turtleBody(t, ids, referenced, nativeStyle, indent + "    ") + " ]" : ids.get(t));
            }
            properties.add("mm:" + r.getName() + " " + String.join(", ", targets));
        }
        return String.join(" ;\n" + indent, properties);
    }

    private static String literal(EAttribute a, Object value, boolean nativeStyle) {
        String s = EcoreUtil.convertToString(a.getEAttributeType(), value);
        Class<?> c = a.getEAttributeType().getInstanceClass();
        if (nativeStyle && (c == int.class || c == boolean.class || c == double.class || c == long.class)) return s;
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }
}
