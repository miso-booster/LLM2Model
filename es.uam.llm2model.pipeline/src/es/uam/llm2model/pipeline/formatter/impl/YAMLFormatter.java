package es.uam.llm2model.pipeline.formatter.impl;

import es.uam.llm2model.pipeline.MetamodelPackages;

import java.util.List;
import java.util.stream.Collectors;

import org.eclipse.emf.ecore.*;

import es.uam.llm2model.pipeline.format.RepresentationFormat;
import es.uam.llm2model.pipeline.formatter.Formatter;

/**
 * Serializes a metamodel to YAML using the same structure as {@link JSONFormatter}.
 */
public class YAMLFormatter implements Formatter {

    @Override
    public String format(EPackage metamodel) {

        StringBuilder sb = new StringBuilder();

        sb.append("metamodel:\n");
        sb.append("  name: ").append(quote(metamodel.getName())).append("\n");
        sb.append("  nsURI: ").append(quote(metamodel.getNsURI())).append("\n");
        sb.append("  nsPrefix: ").append(quote(metamodel.getNsPrefix())).append("\n");
        sb.append("  eClasses:");

        boolean hasClasses = false;

        for (EClassifier classifier : MetamodelPackages.allClassifiers(metamodel)) {
            if (classifier instanceof EClass eClass) {
                if (!hasClasses) sb.append("\n");
                appendClass(sb, eClass);
                hasClasses = true;
            }
        }

        if (!hasClasses) sb.append(" []\n");

        // ======================
        // ENUMS (the literal names that enum attribute values must use)
        // ======================
        List<EEnum> enums = JSONFormatter.enums(metamodel);
        if (!enums.isEmpty()) {
            sb.append("  eEnums:\n");
            for (EEnum eEnum : enums) {
                sb.append("    - name: ").append(quote(eEnum.getName())).append("\n");
                sb.append("      literals: [");
                sb.append(eEnum.getELiterals().stream().map(l -> quote(l.getName()))
                        .collect(Collectors.joining(", ")));
                sb.append("]\n");
            }
        }

        return sb.toString();
    }

    private void appendClass(StringBuilder sb, EClass eClass) {

        // ======================
        // CLASS METADATA
        // ======================
        sb.append("    - name: ").append(quote(eClass.getName())).append("\n");
        sb.append("      abstract: ").append(eClass.isAbstract()).append("\n");

        // ======================
        // SUPERTYPES
        // ======================
        sb.append("      superTypes: [");
        for (int i = 0; i < MetamodelPackages.superTypes(eClass).size(); i++) {
            EClass sup = MetamodelPackages.superTypes(eClass).get(i);
            sb.append(quote(sup.getName()));
            if (i < MetamodelPackages.superTypes(eClass).size() - 1) sb.append(", ");
        }
        sb.append("]\n");

        // ======================
        // ATTRIBUTES
        // ======================
        sb.append("      attributes:");

        if (MetamodelPackages.attributes(eClass).isEmpty()) {
            sb.append(" []\n");
        } else {
            sb.append("\n");
            for (EAttribute attr : MetamodelPackages.attributes(eClass)) {
                sb.append("        - name: ").append(quote(attr.getName())).append("\n");
                sb.append("          type: ").append(quote(attr.getEType().getName())).append("\n");
                sb.append("          lowerBound: ").append(attr.getLowerBound()).append("\n");
                sb.append("          upperBound: ").append(formatUpper(attr.getUpperBound())).append("\n");
            }
        }

        // ======================
        // REFERENCES
        // ======================
        sb.append("      references:");

        if (MetamodelPackages.references(eClass).isEmpty()) {
            sb.append(" []\n");
        } else {
            sb.append("\n");
            for (EReference ref : MetamodelPackages.references(eClass)) {
                sb.append("        - name: ").append(quote(ref.getName())).append("\n");
                sb.append("          type: ").append(quote(ref.getEType().getName())).append("\n");
                sb.append("          containment: ").append(ref.isContainment()).append("\n");
                sb.append("          lowerBound: ").append(ref.getLowerBound()).append("\n");
                sb.append("          upperBound: ").append(formatUpper(ref.getUpperBound())).append("\n");
                sb.append("          eOpposite: ")
                  .append(ref.getEOpposite() != null ? quote(ref.getEOpposite().getName()) : "null")
                  .append("\n");
            }
        }
    }

    private String formatUpper(int upperBound) {
        return upperBound == EStructuralFeature.UNBOUNDED_MULTIPLICITY
                ? "\"*\""
                : String.valueOf(upperBound);
    }

    /** Double-quotes a scalar, so YAML special characters are safe. */
    private String quote(String value) {
        if (value == null) return "null";
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    @Override
    public RepresentationFormat getFormat() {
        return RepresentationFormat.YAML;
    }
}
