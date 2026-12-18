package es.uam.llm2model.pipeline.extractor;

import org.eclipse.emf.ecore.EDataType;
import org.eclipse.emf.ecore.EEnum;
import org.eclipse.emf.ecore.EEnumLiteral;
import org.eclipse.emf.ecore.util.EcoreUtil;

/** Converts the textual value of an attribute into the value EMF expects for its data type. */
public final class AttributeValues {

    private AttributeValues() {
    }

    public static Object fromString(EDataType type, String text) {
        if (type instanceof EEnum eEnum) {
            return enumLiteral(eEnum, text).getInstance();
        }
        try {
            return EcoreUtil.createFromString(type, text);
        } catch (RuntimeException e) {
            throw new RuntimeException("Invalid value '" + text + "' for type " + type.getName(), e);
        }
    }

    private static EEnumLiteral enumLiteral(EEnum eEnum, String text) {
        String name = text.trim();
        if (name.startsWith(eEnum.getName() + ".")) {
            name = name.substring(eEnum.getName().length() + 1);
        }
        EEnumLiteral literal = eEnum.getEEnumLiteral(name);
        if (literal == null) {
            literal = eEnum.getEEnumLiteralByLiteral(name);
        }
        if (literal == null) {
            throw new RuntimeException("Unknown literal '" + text + "' of enum " + eEnum.getName());
        }
        return literal;
    }
}
