package es.uam.llm2model.pipeline.format;

import es.uam.llm2model.pipeline.MetamodelPackages;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.XMLLoad;
import org.eclipse.emf.ecore.xmi.XMLResource;
import org.eclipse.emf.ecore.xmi.impl.SAXXMIHandler;
import org.eclipse.emf.ecore.xmi.impl.XMILoadImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Loads XMI models. An explicit container reference must name the object's direct container
 * (see {@link MetamodelPackages#checkContainer}).
 */
public final class XmiSupport {

    private XmiSupport() {
    }

    /** An explicit container reference: the object, the reference and the identifier it names. */
    private record ContainerValue(EObject source, EReference reference, String id) {
    }

    /**
     * Loads an XMI model conforming to the given metamodel.
     *
     * @throws Exception if the XMI cannot be loaded or a container reference is inconsistent
     */
    public static Resource load(String text, EPackage metamodel, Map<?, ?> options) throws Exception {
        ResourceSet resourceSet = new ResourceSetImpl();
        MetamodelPackages.register(resourceSet.getPackageRegistry(), metamodel);

        List<ContainerValue> containerValues = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        XMIResourceImpl resource = new XMIResourceImpl(URI.createURI("dummy.xmi")) {
            @Override
            protected XMLLoad createXMLLoad() {
                return new XMILoadImpl(createXMLHelper()) {
                    @Override
                    protected DefaultHandler makeDefaultHandler() {
                        return new SAXXMIHandler(resource, helper, options) {
                            @Override
                            protected void setAttribValue(EObject object, String name, String value) {
                                EStructuralFeature feature = getFeature(object, null, name, false);
                                if (feature instanceof EReference ref && ref.isContainer()) {
                                    containerValues.add(new ContainerValue(object, ref, value));
                                } else if (feature instanceof EReference ref && ref.isContainment()) {
                                    // the object it names is nested elsewhere: EMF would move it silently
                                    problems.add("Containment reference '" + ref.getName() + "' of class " + object.eClass().getName()
                                            + " must hold nested elements, but it names objects by identifier: '" + value.trim() + "'");
                                } else if (feature instanceof EReference ref && !ref.isMany() && value.trim().contains(" ")) {
                                    // EMF would keep one of the identifiers and drop the others silently
                                    problems.add("Reference '" + ref.getName() + "' of class " + object.eClass().getName()
                                            + " is single-valued, but it names several objects: '" + value.trim() + "'");
                                } else {
                                    super.setAttribValue(object, name, value);
                                }
                            }

                            @Override
                            protected void handleFeature(String prefix, String name) {
                                // A nested element must be a containment
                                EObject object = objects.peekEObject();
                                if (object != null && getFeature(object, prefix, name, true) instanceof EReference ref
                                        && !ref.isContainment() && !ref.isContainer()) {
                                    problems.add("Reference '" + ref.getName() + "' of class " + object.eClass().getName()
                                            + " is not a containment, so it must be an attribute with the xmi:id of its target ("
                                            + ref.getName() + "=\"id\"), but it is written as a nested element");
                                }
                                super.handleFeature(prefix, name);
                            }
                        };
                    }
                };
            }
        };
        resourceSet.getResources().add(resource);
        // Keeps a single-valued reference whose opposite is many when only that end is written
        Map<Object, Object> loadOptions = new HashMap<>();
        if (options != null) loadOptions.putAll(options);
        loadOptions.put(XMLResource.OPTION_DEFER_IDREF_RESOLUTION, Boolean.TRUE);
        try {
            resource.load(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), loadOptions);
        } catch (Exception e) {
            // the problems found while reading explain the failure better than what EMF stops at
            if (problems.isEmpty()) throw e;
        }
        if (!problems.isEmpty()) throw new RuntimeException(String.join("; ", problems));

        // only the first root is the model: the others would be dropped silently
        if (resource.getContents().size() > 1) {
            List<EObject> roots = resource.getContents();
            throw MetamodelPackages.notContained(roots.get(0), roots.subList(1, roots.size()).stream()
                    .map(o -> o.eClass().getName()).toList());
        }

        for (ContainerValue value : containerValues) {
            String id = value.id().trim();
            if (id.startsWith("#")) id = id.substring(1);
            EObject target = id.isEmpty() || id.contains(" ") ? null : resource.getEObject(id);
            if (target == null) {
                throw new RuntimeException("Container reference '" + value.reference().getName() + "' of class "
                        + value.source().eClass().getName() + " names '" + value.id() + "', which is not an object identifier");
            }
            MetamodelPackages.setReference(value.source(), value.reference(), target);
        }
        return resource;
    }
}
