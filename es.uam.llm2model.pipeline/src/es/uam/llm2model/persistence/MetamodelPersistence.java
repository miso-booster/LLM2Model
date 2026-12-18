package es.uam.llm2model.persistence;

import es.uam.llm2model.pipeline.MetamodelPackages;

import java.io.IOException;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EDataType;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.ETypedElement;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.XMLResource;
import org.eclipse.emf.ecore.xmi.impl.EcoreResourceFactoryImpl;

/** Loads and saves Ecore metamodels. */
public class MetamodelPersistence {

    /**
     * Loads an Ecore metamodel from the classpath.
     *
     * @param filePath path inside the resources folder
     * @return the root {@link EPackage}
     * @throws RuntimeException if the metamodel cannot be loaded
     */
    public static EPackage loadEcore(String filePath) {

        try {
            // Register Ecore factory
            Resource.Factory.Registry.INSTANCE
                .getExtensionToFactoryMap()
                .put("ecore", new EcoreResourceFactoryImpl());

            // Locate resource in classpath
            URL url = Thread.currentThread()
                .getContextClassLoader()
                .getResource(filePath);

            if (url == null) {
                throw new RuntimeException(
                    "Ecore file not found: " + filePath
                );
            }

            // Create EMF resource set; references to Ecore's own model file (relative, e.g.
            // ../../org.eclipse.emf.ecore/model/Ecore.ecore, or platform:/plugin/...) resolve
            // to the built-in Ecore package, which is not on disk outside Eclipse
            ResourceSet resourceSet = new ResourceSetImpl() {
                @Override
                public Resource getResource(URI resourceUri, boolean loadOnDemand) {
                    if (isEcoreModel(resourceUri)) {
                        return EcorePackage.eINSTANCE.eResource();
                    }
                    return super.getResource(resourceUri, loadOnDemand);
                }
            };

            // Load resource
            URI uri = URI.createURI(url.toString());
            Resource resource = resourceSet.getResource(uri, true);

            // Return root package
            EPackage ePackage =
                (EPackage) resource.getContents().get(0);

            resolveUmlTypes(resource);

            // Register metamodel
            MetamodelPackages.allowGeneratedSuperTypes(ePackage);
            MetamodelPackages.register(EPackage.Registry.INSTANCE, ePackage);

            return ePackage;

        } catch (Exception e) {
            throw new RuntimeException(
                "Error loading Ecore metamodel: " + filePath,
                e
            );
        }
    }

    /** Replaces the UML primitive types, which are unresolved proxies outside Eclipse, by their Ecore equivalents. */
    private static void resolveUmlTypes(Resource resource) {
        resource.getAllContents().forEachRemaining(o -> {
            if (o instanceof ETypedElement typed && typed.getEType() != null && typed.getEType().eIsProxy()) {
                URI proxy = ((InternalEObject) typed.getEType()).eProxyURI();
                if (proxy.trimFragment().toString().endsWith("org.eclipse.uml2.types/model/Types.ecore")) {
                    EDataType ecoreType = switch (proxy.fragment()) {
                        case "//Boolean" -> EcorePackage.Literals.EBOOLEAN;
                        case "//Integer", "//UnlimitedNatural" -> EcorePackage.Literals.EINT;
                        case "//Real" -> EcorePackage.Literals.EDOUBLE;
                        default -> EcorePackage.Literals.ESTRING;
                    };
                    typed.setEType(ecoreType);
                }
            }
        });
    }

    private static boolean isEcoreModel(URI uri) {
        return uri.toString().endsWith("org.eclipse.emf.ecore/model/Ecore.ecore");
    }

    /**
     * Saves an Ecore metamodel to disk.
     *
     * @param metamodel the metamodel to save
     * @param filePath  output file path
     * @throws RuntimeException if the metamodel cannot be saved
     */
    public static void saveEcore(EPackage metamodel, String filePath) {

        try {
            // Register Ecore factory
            Resource.Factory.Registry.INSTANCE
                .getExtensionToFactoryMap()
                .put("ecore", new EcoreResourceFactoryImpl());

            // Create resource set
            ResourceSet resourceSet = new ResourceSetImpl();

            // Create resource
            Resource resource = resourceSet.createResource(
                URI.createFileURI(filePath)
            );

            // Add metamodel
            resource.getContents().add(metamodel);

            // Save options
            Map<String, Object> options = new HashMap<>();
            options.put(XMLResource.OPTION_FORMATTED, true);

            // Save resource
            resource.save(options);

        } catch (IOException e) {
            throw new RuntimeException(
                "Error saving Ecore metamodel to: " + filePath,
                e
            );
        }
    }
}