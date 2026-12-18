package es.uam.llm2model.pipeline.formatter.impl;

import es.uam.llm2model.pipeline.MetamodelPackages;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.eclipse.emf.ecore.*;

import es.uam.llm2model.pipeline.format.RdfSupport;
import es.uam.llm2model.pipeline.format.RepresentationFormat;
import es.uam.llm2model.pipeline.formatter.Formatter;

/**
 * Serializes a metamodel as RDF (Turtle) using the Ecore vocabulary, with the same information as
 * {@link JSONFormatter}.
 */
public class RDFFormatter implements Formatter {

    private static final Set<String> RESERVED_PREFIXES = Set.of("rdf", "rdfs", "xsd", "ecore", "");

    @Override
    public String format(EPackage metamodel) {

        String prefix = prefix(metamodel);
        StringBuilder sb = new StringBuilder();

        sb.append("@prefix rdf: <http://www.w3.org/1999/02/22-rdf-syntax-ns#> .\n");
        sb.append("@prefix ecore: <").append(EcorePackage.eNS_URI).append("#> .\n");
        sb.append("@prefix ").append(prefix).append(": <").append(RdfSupport.namespace(metamodel)).append("> .\n\n");

        sb.append("<").append(RdfSupport.iri(metamodel)).append("> a ecore:EPackage ;\n");
        sb.append("    ecore:name ").append(quote(metamodel.getName())).append(" ;\n");
        sb.append("    ecore:nsURI ").append(quote(metamodel.getNsURI())).append(" ;\n");
        sb.append("    ecore:nsPrefix ").append(quote(metamodel.getNsPrefix())).append(" .\n");

        for (EClassifier classifier : MetamodelPackages.allClassifiers(metamodel)) {
            if (classifier instanceof EClass eClass) {
                appendClass(sb, prefix, eClass);
            } else if (classifier instanceof EEnum eEnum) {
                appendEnum(sb, prefix, eEnum);
            }
        }

        return sb.toString();
    }

    private void appendClass(StringBuilder sb, String prefix, EClass eClass) {

        // ======================
        // CLASS METADATA
        // ======================
        List<String> properties = new ArrayList<>();
        properties.add("ecore:abstract " + eClass.isAbstract());

        // ======================
        // SUPERTYPES
        // ======================
        if (!MetamodelPackages.superTypes(eClass).isEmpty()) {
            properties.add("ecore:eSuperTypes " + MetamodelPackages.superTypes(eClass).stream()
                    .map(sup -> prefix + ":" + sup.getName())
                    .collect(Collectors.joining(", ")));
        }

        // ======================
        // ATTRIBUTES AND REFERENCES
        // ======================
        List<String> features = new ArrayList<>();
        for (EAttribute attr : MetamodelPackages.attributes(eClass)) {
            features.add("[ a ecore:EAttribute ; ecore:name " + quote(attr.getName())
                    + " ; ecore:eType " + typeName(prefix, attr.getEType())
                    + " ; ecore:lowerBound " + attr.getLowerBound()
                    + " ; ecore:upperBound " + attr.getUpperBound() + " ]");
        }
        for (EReference ref : MetamodelPackages.references(eClass)) {
            features.add("[ a ecore:EReference ; ecore:name " + quote(ref.getName())
                    + " ; ecore:eType " + typeName(prefix, ref.getEType())
                    + " ; ecore:containment " + ref.isContainment()
                    + " ; ecore:lowerBound " + ref.getLowerBound()
                    + " ; ecore:upperBound " + ref.getUpperBound()
                    + (ref.getEOpposite() != null ? " ; ecore:eOpposite " + quote(ref.getEOpposite().getName()) : "")
                    + " ]");
        }
        if (!features.isEmpty()) {
            properties.add("ecore:eStructuralFeatures\n        " + String.join(" ,\n        ", features));
        }

        sb.append("\n").append(prefix).append(":").append(eClass.getName()).append(" a ecore:EClass ;\n    ")
          .append(String.join(" ;\n    ", properties)).append(" .\n");
    }

    private void appendEnum(StringBuilder sb, String prefix, EEnum eEnum) {
        sb.append("\n").append(prefix).append(":").append(eEnum.getName()).append(" a ecore:EEnum ;\n    ecore:eLiterals ");
        sb.append(eEnum.getELiterals().stream()
                .map(l -> "[ ecore:name " + quote(l.getName()) + " ; ecore:value " + l.getValue() + " ]")
                .collect(Collectors.joining(" ,\n        ")));
        sb.append(" .\n");
    }

    /** Ecore data types as ecore:EString etc.; metamodel types (enums, data types) as prefix:Name. */
    private String typeName(String prefix, EClassifier type) {
        return type.getEPackage() == EcorePackage.eINSTANCE ? "ecore:" + type.getName() : prefix + ":" + type.getName();
    }

    /** Metamodel nsPrefix, unless it is missing, invalid or clashes with a reserved prefix. */
    private String prefix(EPackage metamodel) {
        String nsPrefix = metamodel.getNsPrefix();
        if (nsPrefix == null || RESERVED_PREFIXES.contains(nsPrefix) || !nsPrefix.matches("[A-Za-z][A-Za-z0-9_-]*")) {
            return "mm";
        }
        return nsPrefix;
    }

    /** Turtle string literal. */
    private String quote(String value) {
        if (value == null) value = "";
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r") + "\"";
    }

    @Override
    public RepresentationFormat getFormat() {
        return RepresentationFormat.RDF;
    }
}
