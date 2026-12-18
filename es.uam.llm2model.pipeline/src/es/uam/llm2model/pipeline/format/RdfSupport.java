package es.uam.llm2model.pipeline.format;

import es.uam.llm2model.pipeline.MetamodelPackages;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.eclipse.emf.common.util.EList;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.rdf4j.model.IRI;
import org.eclipse.rdf4j.model.Literal;
import org.eclipse.rdf4j.model.Model;
import org.eclipse.rdf4j.model.Resource;
import org.eclipse.rdf4j.model.Statement;
import org.eclipse.rdf4j.model.Value;
import org.eclipse.rdf4j.model.vocabulary.RDF;
import org.eclipse.rdf4j.rio.RDFFormat;
import org.eclipse.rdf4j.rio.Rio;

/**
 * Strict conversion of RDF (Turtle) models into EMF models.
 * <p>
 * Every instance has exactly one {@code rdf:type} with a concrete class of the metamodel, and each
 * attribute or reference value is a triple whose property is named after the feature. Containment
 * triples define the containment tree, which must have a single root. Any deviation is an error.
 */
public final class RdfSupport {

    /** Base IRI used to resolve relative IRIs (e.g., {@code <#c1>}) in model documents. */
    public static final String BASE_IRI = "http://example.org/model/";

    private RdfSupport() {
    }

    /** Base IRI of a metamodel whose nsURI is not an absolute IRI. */
    public static final String METAMODEL_BASE_IRI = "http://example.org/metamodel/";

    /** RDF namespace of a metamodel's classes and features: its IRI followed by '#'. */
    public static String namespace(EPackage metamodel) {
        String iri = iri(metamodel);
        return iri.endsWith("#") || iri.endsWith("/") ? iri : iri + "#";
    }

    /**
     * The namespace of a metamodel with a relative nsURI, resolved against {@link #BASE_IRI}.
     * It is {@link #namespace(EPackage)} for an absolute nsURI.
     */
    private static String relativeNamespace(EPackage metamodel) {
        String ns = namespace(metamodel);
        return ns.startsWith(METAMODEL_BASE_IRI) ? BASE_IRI + ns.substring(METAMODEL_BASE_IRI.length()) : ns;
    }

    /**
     * IRI of a metamodel: its nsURI or, when it is not an absolute IRI, {@link #METAMODEL_BASE_IRI}
     * followed by the nsURI.
     */
    public static String iri(EPackage metamodel) {
        String nsURI = metamodel.getNsURI() == null ? metamodel.getName() : metamodel.getNsURI();
        try {
            if (new java.net.URI(nsURI).isAbsolute()) return nsURI;
        } catch (java.net.URISyntaxException e) {
            // not an IRI: made relative to the base below
        }
        return METAMODEL_BASE_IRI + nsURI.replaceAll("[^A-Za-z0-9._~/-]", "_");
    }

    /**
     * Parses a Turtle document and builds its EMF model.
     *
     * @return the root object
     * @throws RuntimeException if the text is not valid Turtle or does not conform to the metamodel
     */
    public static EObject load(String text, EPackage metamodel) {
        Model graph;
        try {
            graph = Rio.parse(new StringReader(text), BASE_IRI, RDFFormat.TURTLE);
        } catch (Exception e) {
            throw new RuntimeException("Invalid Turtle: " + e.getMessage(), e);
        }
        return new Builder(graph, metamodel).build();
    }

    private static final class Builder {

        private final Model graph;
        private final EPackage metamodel;
        private final String ns;
        private final String relativeNs;
        private final Map<Resource, EObject> objects = new LinkedHashMap<>();
        private final Map<EObject, Resource> nodes = new LinkedHashMap<>();
        private final List<String> errors = new ArrayList<>();

        Builder(Model graph, EPackage metamodel) {
            this.graph = graph;
            this.metamodel = metamodel;
            this.ns = namespace(metamodel);
            this.relativeNs = relativeNamespace(metamodel);
        }

        EObject build() {
            createInstances();
            if (objects.isEmpty()) errors.add("No instances: every instance needs 'a " + ns + "ClassName'");
            failOnErrors();

            List<Statement> crossReferences = new ArrayList<>();
            for (Statement st : graph) {
                if (st.getPredicate().equals(RDF.TYPE)) continue;
                EObject source = objects.get(st.getSubject());
                if (source == null) {
                    errors.add("Subject " + label(st.getSubject()) + " has properties but no type ('a " + ns + "ClassName')");
                    continue;
                }
                EStructuralFeature feature = feature(source, st.getPredicate());
                if (feature instanceof EAttribute attribute) {
                    setAttribute(source, attribute, st);
                } else if (feature instanceof EReference reference) {
                    if (reference.isContainment()) addReference(source, reference, st);
                    else crossReferences.add(st); // after the containment tree is complete
                }
            }
            failOnErrors();

            for (Statement st : crossReferences) {
                EObject source = objects.get(st.getSubject());
                EReference reference = (EReference) feature(source, st.getPredicate());
                if (reference.isContainer()) checkContainer(source, reference, st);
                else addReference(source, reference, st);
            }
            failOnErrors();

            return root();
        }

        /** One EObject per subject with an rdf:type, in document order. */
        private void createInstances() {
            for (Statement st : graph.filter(null, RDF.TYPE, null)) {
                Resource node = st.getSubject();
                if (objects.containsKey(node)) {
                    errors.add(label(node) + " has more than one rdf:type");
                    continue;
                }
                EClass eClass = eClass(st.getObject());
                if (eClass != null) {
                    EObject object = EcoreUtil.create(eClass);
                    objects.put(node, object);
                    nodes.put(object, node);
                }
            }
        }

        private EClass eClass(Value type) {
            String name = localName(type);
            EClassifier classifier = name == null ? null : MetamodelPackages.classifier(metamodel, name);
            if (!(classifier instanceof EClass eClass)) {
                errors.add("Unknown class " + label(type) + " (classes must be " + ns + "ClassName)");
                return null;
            }
            if (eClass.isAbstract() || eClass.isInterface()) {
                errors.add("Class " + eClass.getName() + " is abstract and cannot be instantiated");
                return null;
            }
            return eClass;
        }

        private EStructuralFeature feature(EObject source, IRI predicate) {
            String name = localName(predicate);
            EStructuralFeature feature = name == null ? null : source.eClass().getEStructuralFeature(name);
            if (feature == null) {
                errors.add("Unknown property " + label(predicate) + " for class " + source.eClass().getName()
                        + " (properties must be " + ns + "featureName)");
            } else if (feature.isDerived() || !feature.isChangeable()) {
                errors.add("Property " + name + " of class " + source.eClass().getName() + " cannot be set");
                return null;
            }
            return feature;
        }

        @SuppressWarnings("unchecked")
        private void setAttribute(EObject source, EAttribute attribute, Statement st) {
            if (!(st.getObject() instanceof Literal literal)) {
                errors.add("Attribute " + attribute.getName() + " of " + label(st.getSubject()) + " needs a literal value, found " + label(st.getObject()));
                return;
            }
            Object value;
            try {
                value = EcoreUtil.createFromString(attribute.getEAttributeType(), literal.getLabel());
            } catch (RuntimeException e) {
                errors.add("Invalid value \"" + literal.getLabel() + "\" for attribute " + attribute.getName() + " ("
                        + attribute.getEAttributeType().getName() + ") of " + label(st.getSubject()));
                return;
            }
            if (attribute.isMany()) {
                ((EList<Object>) source.eGet(attribute)).add(value);
            } else if (source.eIsSet(attribute)) {
                errors.add("Attribute " + attribute.getName() + " of " + label(st.getSubject()) + " is single-valued but has several values");
            } else {
                source.eSet(attribute, value);
            }
        }

        @SuppressWarnings("unchecked")
        private void addReference(EObject source, EReference reference, Statement st) {
            EObject target = target(reference, st);
            if (target == null) return;
            if (reference.isContainment() && target == source) {
                errors.add(label(st.getSubject()) + " cannot contain itself (" + reference.getName() + ")");
                return;
            }
            if (reference.isContainment() && target.eContainer() != null) {
                errors.add(label(st.getObject()) + " is contained more than once (" + target.eContainmentFeature().getName()
                        + " of " + label(nodes.get(target.eContainer())) + " and " + reference.getName() + " of " + label(st.getSubject()) + ")");
                return;
            }
            if (reference.isMany()) {
                EList<EObject> values = (EList<EObject>) source.eGet(reference);
                if (!values.contains(target)) values.add(target);
            } else if (source.eIsSet(reference) && source.eGet(reference) != target) {
                errors.add("Reference " + reference.getName() + " of " + label(st.getSubject()) + " is single-valued but has several values");
            } else {
                source.eSet(reference, target);
            }
        }

        /** Container (opposite of containment) values are implied by containment; only check consistency. */

        /** An explicit container reference must name the direct container; nothing is set. */
        private void checkContainer(EObject source, EReference reference, Statement st) {
            EObject target = target(reference, st);
            if (target != null && source.eContainer() != target) {
                errors.add("Container reference " + reference.getName() + " of " + label(st.getSubject()) + " names "
                        + label(st.getObject()) + ", which is not its direct container (container references follow containment; they can be omitted)");
            }
        }

        private EObject target(EReference reference, Statement st) {
            if (!(st.getObject() instanceof Resource node)) {
                errors.add("Reference " + reference.getName() + " of " + label(st.getSubject()) + " needs an instance, found literal " + label(st.getObject()));
                return null;
            }
            EObject target = objects.get(node);
            if (target == null) {
                errors.add("Reference " + reference.getName() + " of " + label(st.getSubject()) + " points to "
                        + label(node) + ", which is not a typed instance");
                return null;
            }
            if (!MetamodelPackages.isKindOf(reference.getEReferenceType(), target.eClass())) {
                errors.add("Reference " + reference.getName() + " of " + label(st.getSubject()) + " expects "
                        + reference.getEReferenceType().getName() + " but " + label(node) + " is a " + target.eClass().getName());
                return null;
            }
            return target;
        }

        /** The single object without container; all others must be reachable from it. */
        private EObject root() {
            List<EObject> roots = objects.values().stream().filter(o -> o.eContainer() == null).toList();
            if (roots.size() != 1) {
                String names = String.join(", ", roots.stream().limit(5).map(o -> label(nodes.get(o))).toList());
                throw new RuntimeException("Invalid RDF model: expected exactly one root (an instance not contained in another), found "
                        + roots.size() + (roots.isEmpty() ? " (containment cycle)" : ": " + names + (roots.size() > 5 ? ", ..." : "")));
            }
            return roots.get(0);
        }

        private String localName(Value value) {
            if (value instanceof IRI iri) {
                for (String namespace : List.of(ns, relativeNs)) {
                    if (iri.stringValue().startsWith(namespace)) {
                        String name = iri.stringValue().substring(namespace.length());
                        return name.isEmpty() ? null : name;
                    }
                }
            }
            return null;
        }

        private static String label(Value value) {
            if (value == null) return "?";
            if (value instanceof IRI iri) return "<" + iri.stringValue() + ">";
            if (value instanceof Literal literal) return "\"" + literal.getLabel() + "\"";
            return "_:" + value.stringValue();
        }

        private void failOnErrors() {
            if (errors.isEmpty()) return;
            int max = 10;
            throw new RuntimeException("Invalid RDF model (" + errors.size() + " problem(s)): "
                    + String.join("; ", errors.subList(0, Math.min(max, errors.size())))
                    + Optional.of(errors.size()).filter(n -> n > max).map(n -> "; ...").orElse(""));
        }
    }
}
