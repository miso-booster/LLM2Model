package es.uam.llm2model.pipeline.formatter.impl;

import es.uam.llm2model.pipeline.MetamodelPackages;

import java.util.List;
import java.util.stream.Collectors;

import org.eclipse.emf.ecore.*;

import es.uam.llm2model.pipeline.format.RepresentationFormat;
import es.uam.llm2model.pipeline.formatter.Formatter;

public class JSONFormatter implements Formatter {

    @Override
    public String format(EPackage metamodel) {

        StringBuilder sb = new StringBuilder();

        sb.append("{\n");
        sb.append("  \"metamodel\": {\n");
        sb.append("    \"name\": \"").append(metamodel.getName()).append("\",\n");
        sb.append("    \"nsURI\": \"").append(metamodel.getNsURI()).append("\",\n");
        sb.append("    \"nsPrefix\": \"").append(metamodel.getNsPrefix()).append("\",\n");
        sb.append("    \"eClasses\": [\n");

        int count = 0;
        int total = (int) MetamodelPackages.allClassifiers(metamodel)
                .stream()
                .filter(c -> c instanceof EClass)
                .count();

        for (EClassifier classifier : MetamodelPackages.allClassifiers(metamodel)) {
            if (classifier instanceof EClass eClass) {

                appendClass(sb, eClass);

                count++;
                if (count < total) sb.append(",");
                sb.append("\n");
            }
        }

        List<EEnum> enums = enums(metamodel);
        sb.append(enums.isEmpty() ? "    ]\n" : "    ],\n");

        // ======================
        // ENUMS (the literal names that enum attribute values must use)
        // ======================
        if (!enums.isEmpty()) {
            sb.append("    \"eEnums\": [\n");
            for (int i = 0; i < enums.size(); i++) {
                EEnum eEnum = enums.get(i);
                sb.append("      {\"name\": \"").append(eEnum.getName()).append("\", \"literals\": [");
                sb.append(eEnum.getELiterals().stream().map(l -> "\"" + l.getName() + "\"")
                        .collect(Collectors.joining(", ")));
                sb.append("]}");
                if (i < enums.size() - 1) sb.append(",");
                sb.append("\n");
            }
            sb.append("    ]\n");
        }

        sb.append("  }\n");
        sb.append("}");

        return sb.toString();
    }

    private void appendClass(StringBuilder sb, EClass eClass) {

        sb.append("      {\n");

        // ======================
        // CLASS METADATA
        // ======================
        sb.append("        \"name\": \"").append(eClass.getName()).append("\",\n");
        sb.append("        \"abstract\": ").append(eClass.isAbstract()).append(",\n");

        // ======================
        // SUPERTYPES
        // ======================
        sb.append("        \"superTypes\": [");
        for (int i = 0; i < MetamodelPackages.superTypes(eClass).size(); i++) {
            EClass sup = MetamodelPackages.superTypes(eClass).get(i);
            sb.append("\"").append(sup.getName()).append("\"");
            if (i < MetamodelPackages.superTypes(eClass).size() - 1) sb.append(", ");
        }
        sb.append("],\n");

        // ======================
        // ATTRIBUTES
        // ======================
        sb.append("        \"attributes\": [\n");

        for (int i = 0; i < MetamodelPackages.attributes(eClass).size(); i++) {
            EAttribute attr = MetamodelPackages.attributes(eClass).get(i);

            sb.append("          {\n");
            sb.append("            \"name\": \"").append(attr.getName()).append("\",\n");
            sb.append("            \"type\": \"").append(attr.getEType().getName()).append("\",\n");
            sb.append("            \"lowerBound\": ").append(attr.getLowerBound()).append(",\n");
            sb.append("            \"upperBound\": ").append(formatUpper(attr.getUpperBound())).append("\n");
            sb.append("          }");

            if (i < MetamodelPackages.attributes(eClass).size() - 1) sb.append(",");
            sb.append("\n");
        }

        sb.append("        ],\n");

        // ======================
        // REFERENCES
        // ======================
        sb.append("        \"references\": [\n");

        for (int i = 0; i < MetamodelPackages.references(eClass).size(); i++) {
            EReference ref = MetamodelPackages.references(eClass).get(i);

            sb.append("          {\n");
            sb.append("            \"name\": \"").append(ref.getName()).append("\",\n");
            sb.append("            \"type\": \"").append(ref.getEType().getName()).append("\",\n");
            sb.append("            \"containment\": ").append(ref.isContainment()).append(",\n");
            sb.append("            \"lowerBound\": ").append(ref.getLowerBound()).append(",\n");
            sb.append("            \"upperBound\": ").append(formatUpper(ref.getUpperBound())).append(",\n");

            sb.append("            \"eOpposite\": ");
            if (ref.getEOpposite() != null) {
                sb.append("\"").append(ref.getEOpposite().getName()).append("\"");
            } else {
                sb.append("null");
            }

            sb.append("\n          }");

            if (i < MetamodelPackages.references(eClass).size() - 1) sb.append(",");
            sb.append("\n");
        }

        sb.append("        ]\n");
        sb.append("      }");
    }

    /** The enumerations of the metamodel, in declaration order. */
    static List<EEnum> enums(EPackage metamodel) {
        return MetamodelPackages.allClassifiers(metamodel).stream()
                .filter(c -> c instanceof EEnum).map(c -> (EEnum) c).toList();
    }

    private String formatUpper(int upperBound) {
        return upperBound == EStructuralFeature.UNBOUNDED_MULTIPLICITY
                ? "\"*\""
                : String.valueOf(upperBound);
    }

    @Override
    public RepresentationFormat getFormat() {
        return RepresentationFormat.JSON;
    }
}