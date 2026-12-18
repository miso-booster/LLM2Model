package es.uam.llm2model.persistence;

import es.uam.llm2model.pipeline.MetamodelPackages;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.XMLResource;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;

/** Loads and saves EMF models in XMI format. */
public class ModelPersistence {

    /**
     * Saves an EMF model as an XMI file.
     *
     * @param model the root model object
     * @param filePath output file path
     * @throws RuntimeException if the model cannot be saved
     */
	public static void saveXMI(EObject model, String filePath) {

	    try {
	        // Ensure parent directories exist
	        Path path = Paths.get(filePath);

	        if (path.getParent() != null) {
	            Files.createDirectories(path.getParent());
	        }

	        // Register XMI factory
	        Resource.Factory.Registry.INSTANCE
	            .getExtensionToFactoryMap()
	            .put("xmi", new XMIResourceFactoryImpl());

	        // Create resource set
	        ResourceSet resourceSet = new ResourceSetImpl();

	        // Create resource
	        Resource resource = resourceSet.createResource(
	            URI.createFileURI(path.toAbsolutePath().toString())
	        );

	        if (resource == null) {
	            throw new RuntimeException("Could not create EMF resource for: " + filePath);
	        }

	        // Add model
	        resource.getContents().add(model);

	        // Save options
	        Map<String, Object> options = new HashMap<>();
	        options.put(XMLResource.OPTION_FORMATTED, true);

	        // Save
	        resource.save(options);

	    } catch (IOException e) {
	        throw new RuntimeException(
	            "Error saving model to: " + filePath,
	            e
	        );
	    }
	}

    /**
     * Loads an EMF model from an XMI file.
     *
     * @param filePath path to the XMI file
     * @param metamodel the metamodel associated with the model
     * @return the root {@link EObject}
     * @throws RuntimeException if the model cannot be loaded
     */
    public static EObject loadXMI(String filePath, EPackage metamodel) {

        try {
            // Register metamodel
            MetamodelPackages.register(EPackage.Registry.INSTANCE, metamodel);

            // Register XMI factory
            Resource.Factory.Registry.INSTANCE
                .getExtensionToFactoryMap()
                .put("xmi", new XMIResourceFactoryImpl());

            // Create resource set
            ResourceSet resourceSet = new ResourceSetImpl();

            // Load resource
            Resource resource = resourceSet.getResource(
                URI.createFileURI(filePath),
                true
            );

            // Return root object
            return resource.getContents().get(0);

        } catch (Exception e) {
            throw new RuntimeException(
                "Error loading model from: " + filePath,
                e
            );
        }
    }
}