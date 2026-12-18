package es.uam.llm2model.pipeline.formatter.impl;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EModelElement;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;

import es.uam.llm2model.pipeline.format.RepresentationFormat;
import es.uam.llm2model.pipeline.formatter.Formatter;

/**
 * Serializes a metamodel to XMI. Only its structure is given (classes, features, types and literals):
 * annotations and operations are left out.
 */
public class XMIFormatter implements Formatter {

    /**
     * Serializes a metamodel to XMI.
     *
     * @param metamodel the metamodel; it is not modified
     * @return the XMI text of the metamodel
     * @throws RuntimeException if the metamodel cannot be serialized
     */
    @Override
    public String format(EPackage metamodel) {
        try {
            Resource resource = new XMIResourceImpl();
            resource.getContents().add(structureOnly(metamodel));

            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            resource.save(outputStream, Collections.emptyMap());

            return outputStream.toString();
        } catch (IOException e) {
            throw new RuntimeException("Error serializing metamodel to XMI", e);
        }
    }

    /** A copy of the metamodel without annotations and operations. */
    static EPackage structureOnly(EPackage metamodel) {
        EPackage copy = EcoreUtil.copy(metamodel);
        // collected first: clearing while the tree is iterated breaks the iterator
        List<EObject> elements = new ArrayList<>();
        copy.eAllContents().forEachRemaining(elements::add);
        elements.add(copy);
        for (EObject element : elements) {
            if (element instanceof EModelElement modelElement) modelElement.getEAnnotations().clear();
            if (element instanceof EClass eClass) eClass.getEOperations().clear();
        }
        return copy;
    }

    /** @return {@link RepresentationFormat#XML} */
    @Override
    public RepresentationFormat getFormat() {
        return RepresentationFormat.XML;
    }
}
