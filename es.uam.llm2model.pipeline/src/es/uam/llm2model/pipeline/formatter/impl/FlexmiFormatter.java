package es.uam.llm2model.pipeline.formatter.impl;

import es.uam.llm2model.pipeline.MetamodelPackages;

import java.util.stream.Collectors;

import org.eclipse.emf.ecore.*;

import es.uam.llm2model.pipeline.format.RepresentationFormat;
import es.uam.llm2model.pipeline.formatter.Formatter;

/**
 * Serializes a metamodel as a Flexmi XML model of the Ecore metamodel,
 * using exact Ecore class and feature names.
 */
public class FlexmiFormatter implements Formatter {

    @Override
    public String format(EPackage metamodel) {

        StringBuilder sb = new StringBuilder();

        sb.append("<?nsuri ").append(EcorePackage.eNS_URI).append("?>\n");
        sb.append("<EPackage name=").append(quote(metamodel.getName()))
          .append(" nsURI=").append(quote(metamodel.getNsURI()))
          .append(" nsPrefix=").append(quote(metamodel.getNsPrefix()))
          .append(">\n");

        for (EClassifier classifier : MetamodelPackages.allClassifiers(metamodel)) {
            if (classifier instanceof EClass eClass) {
                appendClass(sb, eClass);
            } else if (classifier instanceof EEnum eEnum) {
                appendEnum(sb, eEnum);
            } else if (classifier instanceof EDataType eDataType) {
                sb.append("  <EDataType name=").append(quote(eDataType.getName()))
                  .append(" instanceClassName=").append(quote(eDataType.getInstanceClassName()))
                  .append("/>\n");
            }
        }

        sb.append("</EPackage>\n");

        return sb.toString();
    }

    private void appendClass(StringBuilder sb, EClass eClass) {

        // ======================
        // CLASS METADATA
        // ======================
        sb.append("  <EClass name=").append(quote(eClass.getName()))
          .append(" abstract=").append(quote(String.valueOf(eClass.isAbstract())));

        // ======================
        // SUPERTYPES
        // ======================
        if (!MetamodelPackages.superTypes(eClass).isEmpty()) {
            sb.append(" eSuperTypes=").append(quote(MetamodelPackages.superTypes(eClass).stream()
                    .map(EClass::getName)
                    .collect(Collectors.joining(", "))));
        }

        if (MetamodelPackages.features(eClass).isEmpty()) {
            sb.append("/>\n");
            return;
        }
        sb.append(">\n");

        // ======================
        // ATTRIBUTES
        // ======================
        for (EAttribute attr : MetamodelPackages.attributes(eClass)) {
            sb.append("    <EAttribute name=").append(quote(attr.getName()))
              .append(" eType=").append(quote(attr.getEType().getName()))
              .append(" lowerBound=").append(quote(String.valueOf(attr.getLowerBound())))
              .append(" upperBound=").append(quote(String.valueOf(attr.getUpperBound())))
              .append("/>\n");
        }

        // ======================
        // REFERENCES
        // ======================
        for (EReference ref : MetamodelPackages.references(eClass)) {
            sb.append("    <EReference name=").append(quote(ref.getName()))
              .append(" eType=").append(quote(ref.getEType().getName()))
              .append(" containment=").append(quote(String.valueOf(ref.isContainment())))
              .append(" lowerBound=").append(quote(String.valueOf(ref.getLowerBound())))
              .append(" upperBound=").append(quote(String.valueOf(ref.getUpperBound())));
            if (ref.getEOpposite() != null) {
                sb.append(" eOpposite=").append(quote(ref.getEOpposite().getName()));
            }
            sb.append("/>\n");
        }

        sb.append("  </EClass>\n");
    }

    private void appendEnum(StringBuilder sb, EEnum eEnum) {
        sb.append("  <EEnum name=").append(quote(eEnum.getName())).append(">\n");
        for (EEnumLiteral literal : eEnum.getELiterals()) {
            sb.append("    <EEnumLiteral name=").append(quote(literal.getName()))
              .append(" value=").append(quote(String.valueOf(literal.getValue())))
              .append("/>\n");
        }
        sb.append("  </EEnum>\n");
    }

    /**
     * Returns a double-quoted, XML-escaped attribute value.
     */
    private String quote(String value) {
        if (value == null) value = "";
        return "\"" + value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;") + "\"";
    }

    @Override
    public RepresentationFormat getFormat() {
        return RepresentationFormat.FLEXMI;
    }
}
