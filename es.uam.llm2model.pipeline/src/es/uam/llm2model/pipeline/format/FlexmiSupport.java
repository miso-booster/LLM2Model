package es.uam.llm2model.pipeline.format;

import es.uam.llm2model.pipeline.MetamodelPackages;

import java.io.ByteArrayInputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.ProcessingInstruction;
import org.xml.sax.InputSource;

/**
 * Strict loading of Flexmi (https://eclipse.org/epsilon/doc/flexmi/) models.
 * <p>
 * Only plain Flexmi XML is accepted: features that run code or read other resources are rejected,
 * and any Flexmi warning makes the load fail.
 */
public final class FlexmiSupport {

    private static final Set<String> RESERVED_ATTRIBUTES = Set.of("var", "local", "global");
    private static final int MAX_REPORTED_PROBLEMS = 10;

    private FlexmiSupport() {
    }

    /**
     * Loads a Flexmi model conforming to the given metamodel.
     *
     * @throws RuntimeException if the text is not strictly valid Flexmi
     */
    public static Resource load(String text, EPackage metamodel) {
        checkPlainFlexmi(text, metamodel);

        ResourceSet resourceSet = new ResourceSetImpl();
        MetamodelPackages.register(resourceSet.getPackageRegistry(), metamodel);
        StrictFlexmiResource resource = new StrictFlexmiResource(URI.createURI("model.flexmi"));
        resourceSet.getResources().add(resource);

        try {
            resource.load(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), null);
        } catch (Exception e) {
            throw new RuntimeException("Invalid Flexmi: " + e.getMessage(), e);
        }

        List<String> problems = new ArrayList<>();
        for (Resource.Diagnostic d : resource.getErrors()) problems.add(describe(d));
        for (Resource.Diagnostic d : resource.getWarnings()) problems.add(describe(d));
        if (!problems.isEmpty()) {
            throw new RuntimeException("Invalid Flexmi (" + problems.size() + " problem(s)): "
                    + String.join("; ", problems.subList(0, Math.min(problems.size(), MAX_REPORTED_PROBLEMS))));
        }
        if (resource.getContents().size() != 1) {
            throw new RuntimeException("Invalid Flexmi: expected exactly one root object, found "
                    + resource.getContents().size());
        }
        return resource;
    }

    private static String describe(Resource.Diagnostic diagnostic) {
        return "line " + diagnostic.getLine() + ": " + diagnostic.getMessage();
    }

    /** Rejects anything beyond plain Flexmi XML: elements, attributes and an optional nsuri processing instruction. */
    private static void checkPlainFlexmi(String text, EPackage metamodel) {
        if (!text.strip().startsWith("<")) {
            throw new RuntimeException("Invalid Flexmi: only the XML flavour of Flexmi is supported");
        }

        Document document;
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            builder.setErrorHandler(null);
            document = builder.parse(new InputSource(new StringReader(text)));
        } catch (Exception e) {
            throw new RuntimeException("Invalid Flexmi: malformed XML: " + e.getMessage(), e);
        }
        checkNode(document, metamodel);
    }

    private static void checkNode(Node node, EPackage metamodel) {
        if (node instanceof ProcessingInstruction pi) {
            if (!"nsuri".equals(pi.getTarget())) {
                throw new RuntimeException("Invalid Flexmi: processing instruction <?" + pi.getTarget()
                        + "?> is not allowed (only <?nsuri " + metamodel.getNsURI() + "?>)");
            }
            if (!metamodel.getNsURI().equals(pi.getData().trim())) {
                throw new RuntimeException("Invalid Flexmi: <?nsuri " + pi.getData().trim()
                        + "?> does not match the metamodel nsURI " + metamodel.getNsURI());
            }
        } else if (node instanceof Element element) {
            String name = element.getNodeName();
            if (name.contains(":") || name.equals("_")) {
                throw new RuntimeException("Invalid Flexmi: element <" + name + "> is not allowed "
                        + "(no Flexmi templates, EOL or prefixed elements)");
            }
            NamedNodeMap attributes = element.getAttributes();
            for (int i = 0; i < attributes.getLength(); i++) {
                String attribute = attributes.item(i).getNodeName();
                if (attribute.contains(":") || attribute.endsWith("_") || RESERVED_ATTRIBUTES.contains(attribute)) {
                    throw new RuntimeException("Invalid Flexmi: attribute '" + attribute + "' in <" + name
                            + "> is not allowed (no computed, external, variable or prefixed attributes)");
                }
            }
        }
        for (Node child = node.getFirstChild(); child != null; child = child.getNextSibling()) {
            checkNode(child, metamodel);
        }
    }
}
