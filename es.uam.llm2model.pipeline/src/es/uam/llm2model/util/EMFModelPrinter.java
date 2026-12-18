package es.uam.llm2model.util;

import java.util.List;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;

/**
 * Prints an EMF model as a tree: classes, attribute values and contained objects.
 * Cross references are not printed.
 */
public final class EMFModelPrinter {

    private EMFModelPrinter() {
        // Utility class
    }

    /**
     * Prints an EMF model starting from the given root EObject.
     *
     * @param root root of the EMF model
     */
    public static void printModel(EObject root) {
        if (root == null) {
            System.out.println("Model is null");
            return;
        }

        System.out.println("\n--------------------");
        printEObject(root, 0);
    }

    /**
     * Recursively prints an EObject and its containment tree.
     */
    private static void printEObject(EObject obj, int indent) {

        String indentStr = indent(indent);
        String innerIndent = indent(indent + 1);

        // CLASS NAME
        System.out.println(indentStr + obj.eClass().getName() + " {");

        // ATTRIBUTES
        obj.eClass().getEAllAttributes().forEach(attr -> {
            Object value = obj.eGet(attr);
            if (value != null) {
                System.out.println(innerIndent + attr.getName() + " = " + value);
            }
        });

        // CONTAINMENT REFERENCES ONLY
        obj.eClass().getEAllReferences().stream()
                .filter(EReference::isContainment)
                .forEach(ref -> {

                    Object value = obj.eGet(ref);
                    if (value == null) return;

                    if (ref.isMany()) {

                        List<?> list = (List<?>) value;
                        if (list.isEmpty()) return;

                        System.out.println(innerIndent + ref.getName() + " [");

                        for (Object child : list) {
                            if (child instanceof EObject eo) {
                                printEObject(eo, indent + 2);
                            }
                        }

                        System.out.println(innerIndent + "]");

                    } else {

                        if (value instanceof EObject eo) {
                            System.out.println(innerIndent + ref.getName() + " {");
                            printEObject(eo, indent + 2);
                            System.out.println(innerIndent + "}");
                        }
                    }
                });

        System.out.println(indentStr + "}");
    }

    /**
     * Generates indentation spaces.
     */
    private static String indent(int level) {
        return "  ".repeat(level);
    }
}