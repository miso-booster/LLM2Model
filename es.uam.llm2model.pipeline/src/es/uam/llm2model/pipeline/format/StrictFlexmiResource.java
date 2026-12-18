package es.uam.llm2model.pipeline.format;

import es.uam.llm2model.pipeline.MetamodelPackages;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.ENamedElement;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.epsilon.flexmi.EReferenceSlot;
import org.eclipse.epsilon.flexmi.FlexmiResource;
import org.eclipse.epsilon.flexmi.UnresolvedReference;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

/**
 * A {@link FlexmiResource} without approximate matching: names must match exactly, and inferred classes,
 * containments and references must be unambiguous. Every other case is reported as a warning.
 * Any object may declare an identifier with the {@value #ID_ATTRIBUTE} attribute.
 */
public class StrictFlexmiResource extends FlexmiResource {

    /** Reserved attribute holding a metamodel-independent object identifier. */
    public static final String ID_ATTRIBUTE = "_id";

    private final Map<String, Set<EObject>> idOwners = new HashMap<>();

    public StrictFlexmiResource(URI uri) {
        super(uri);
    }

    @Override
    protected void doLoad(InputStream inputStream, Map<?, ?> options) throws IOException {
        idOwners.clear();
        super.doLoad(inputStream, options);
    }

    @Override
    public void startElement(Element element) {
        super.startElement(element);
        // An attribute-less element matching a containment reference only opens a slot;
        // without child elements it would silently create nothing.
        if (objectStack.peek() instanceof EReferenceSlot && !hasChildElements(element)) {
            addParseWarning("Element <" + element.getNodeName() + "> matches a containment reference but has "
                    + "no attributes and no child elements, so it creates no object");
        }
    }

    @Override
    protected void setAttributes(EObject eObject, Element element) {
        if (element.hasAttribute(ID_ATTRIBUTE)) {
            String id = element.getAttribute(ID_ATTRIBUTE).trim();
            element.removeAttribute(ID_ATTRIBUTE);
            if (id.isEmpty()) {
                addParseWarning("Empty " + ID_ATTRIBUTE + " attribute");
            } else {
                setEObjectId(eObject, id);
            }
        }

        List<EStructuralFeature> features = getCandidateStructuralFeaturesForAttribute(eObject.eClass());
        NamedNodeMap attributes = element.getAttributes();
        for (int i = 0; i < attributes.getLength(); i++) {
            Node attribute = attributes.item(i);
            String name = attribute.getNodeName();
            EStructuralFeature feature = features.stream()
                    .filter(f -> f.getName().equals(name))
                    .findFirst()
                    .orElse(null);
            if (feature == null) {
                addParseWarning("Unknown attribute '" + name + "' for class " + eObject.eClass().getName()
                        + " (attributes must be exact names of attributes or non-containment references)");
            } else if (feature instanceof EReference && "*".equals(attribute.getNodeValue().trim())) {
                addParseWarning("Wildcard '*' is not allowed in reference '" + name + "'");
            }
        }

        super.setAttributes(eObject, element);
    }

    @Override
    protected void setEObjectId(EObject eObject, String id) {
        idOwners.computeIfAbsent(id, k -> new LinkedHashSet<>()).add(eObject);
        // An object may have both an _id and a name; Flexmi's qualified-ID BiMap only
        // accepts one key per object, and references resolve through idOwners anyway.
        if (!localIDs.containsKey(eObject)) {
            super.setEObjectId(eObject, id);
        }
    }

    @Override
    protected boolean resolveReference(UnresolvedReference reference) {
        Set<EObject> owners = idOwners.getOrDefault(reference.getValue(), Set.of());
        if (owners.size() > 1) {
            addParseWarning("Ambiguous identifier '" + reference.getValue() + "' in reference "
                    + reference.getAttributeName() + " (" + owners.size() + " objects use it)",
                    reference.getUri(), reference.getLine());
            return true; // reported here, avoid a second "could not resolve" warning
        }
        if (owners.size() == 1 && reference.getEReference().isContainer()) {
            checkContainer(reference, owners.iterator().next());
            return true; // never set: it would move the object to another container
        }
        if (owners.size() == 1) {
            EObject target = owners.iterator().next();
            // Flexmi's resolve checks the type itself: it does not know that everything is an EObject
            if (!reference.getEReference().getEReferenceType().isInstance(target)
                    && MetamodelPackages.isKindOf(reference.getEReference().getEReferenceType(), target.eClass())) {
                MetamodelPackages.setReference(reference.getEObject(), reference.getEReference(), target);
                return true;
            }
        }
        return owners.size() == 1 && reference.resolve(owners.iterator().next());
    }

    /** An explicit container reference must name the object's direct container. */
    private void checkContainer(UnresolvedReference reference, EObject target) {
        try {
            MetamodelPackages.setReference(reference.getEObject(), reference.getEReference(), target);
        } catch (RuntimeException e) {
            addParseWarning(e.getMessage(), reference.getUri(), reference.getLine());
        }
    }

    @Override
    protected ENamedElement eNamedElementForName(String name, Collection<? extends ENamedElement> candidates,
            boolean fuzzy) {
        if (!fuzzy) {
            for (ENamedElement candidate : candidates) {
                if (candidate.getName().equals(name)) return candidate;
            }
            return null;
        }

        // An exact name wins over Flexmi's similarity ranking
        List<? extends ENamedElement> exact = candidates.stream().filter(c -> c.getName().equals(name)).toList();
        if (exact.size() == 1) return exact.get(0);

        // A containment reference name gives its own type when concrete, as in XMI without xsi:type
        EClass referenceType = concreteTypeOfContainment(name, candidates);
        if (referenceType != null) return referenceType;

        ENamedElement match = super.eNamedElementForName(name, candidates, true);
        if (match == null) return null;
        if (candidates.size() == 1 && isInferredFromExactName(name, match)) return match;

        addParseWarning("No exact match for '" + name + "' (closest: '" + match.getName() + "')");
        return null;
    }

    /**
     * Whether a single candidate is implied by a name of the other element kind: a containment reference
     * name implying its only concrete class, or a class name implying the only containment that can hold it.
     */
    private boolean isInferredFromExactName(String name, ENamedElement match) {
        Object peek = objectStack.isEmpty() ? null : objectStack.peek();
        if (match instanceof EClass eClass && peek instanceof EObject parent) {
            return parent.eClass().getEAllContainments().stream()
                    .anyMatch(r -> r.getName().equals(name) && MetamodelPackages.isKindOf(r.getEReferenceType(), eClass));
        }
        if (match instanceof EReference reference && reference.isContainment()) {
            return getAllConcreteEClasses().stream()
                    .anyMatch(c -> c.getName().equals(name) && MetamodelPackages.isKindOf(reference.getEReferenceType(), c));
        }
        return false;
    }

    /**
     * For an element named after a containment reference, the reference's type if it is a concrete
     * candidate, else null.
     */
    private EClass concreteTypeOfContainment(String name, Collection<? extends ENamedElement> candidates) {
        Object peek = objectStack.isEmpty() ? null : objectStack.peek();
        if (!(peek instanceof EObject parent)) return null;
        return parent.eClass().getEAllContainments().stream()
                .filter(r -> r.getName().equals(name))
                .map(EReference::getEReferenceType)
                .filter(t -> !t.isAbstract() && !t.isInterface() && candidates.contains(t))
                .findFirst().orElse(null);
    }

    private static boolean hasChildElements(Element element) {
        for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element) return true;
        }
        return false;
    }
}
