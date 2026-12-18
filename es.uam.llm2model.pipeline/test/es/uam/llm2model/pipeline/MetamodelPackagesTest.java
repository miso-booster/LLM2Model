package es.uam.llm2model.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.impl.EPackageRegistryImpl;
import org.junit.jupiter.api.Test;

import es.uam.llm2model.pipeline.extractor.ExtractorFactory;
import es.uam.llm2model.pipeline.format.RepresentationFormat;
import es.uam.llm2model.pipeline.formatter.FormatterFactory;
import es.uam.llm2model.testutil.TestMetamodels;

/** Metamodels with subpackages (KDM). */
class MetamodelPackagesTest {

    private static final EPackage KDM = TestMetamodels.load("KDM");

    @Test
    void findsTheClassesOfEverySubpackage() {
        assertEquals(13, MetamodelPackages.allPackages(KDM).size());
        assertEquals(0, KDM.getEClassifiers().size());

        EClass segment = (EClass) MetamodelPackages.classifier(KDM, "Segment");
        assertEquals("kdm", segment.getEPackage().getName());
        assertEquals("code", MetamodelPackages.classifier(KDM, "CodeModel").getEPackage().getName());
        assertNull(MetamodelPackages.classifier(KDM, "NoSuchClass"));
        assertSame(segment.getEPackage(), MetamodelPackages.create(segment).eClass().getEPackage());
    }

    @Test
    void rejectsAClassNameDefinedInTwoSubpackages() {
        EcoreFactory f = EcoreFactory.eINSTANCE;
        EPackage root = f.createEPackage();
        for (String name : List.of("a", "b")) {
            EPackage sub = f.createEPackage();
            sub.setName(name);
            EClass c = f.createEClass();
            c.setName("Item");
            sub.getEClassifiers().add(c);
            root.getESubpackages().add(sub);
        }
        assertThrows(RuntimeException.class, () -> MetamodelPackages.classifier(root, "Item"));
    }

    @Test
    void registersEverySubpackageNamespace() {
        EPackage.Registry registry = new EPackageRegistryImpl();
        MetamodelPackages.register(registry, KDM);
        assertSame(KDM, registry.getEPackage(KDM.getNsURI()));
        assertSame(MetamodelPackages.classifier(KDM, "Segment").getEPackage(),
            registry.getEPackage("http://www.omg.org/spec/KDM/20160201/kdm"));
    }

    /** The generated Java code only calls metamodel.getEClassifier(...) and getEFactoryInstance(). */
    @Test
    void flatViewFindsAndCreatesSubpackageClasses() {
        EPackage view = MetamodelPackages.flatView(KDM);
        EClass codeModel = (EClass) view.getEClassifier("CodeModel");
        EObject object = view.getEFactoryInstance().create(codeModel);
        assertSame(codeModel, object.eClass());
        assertEquals(KDM.getNsURI(), view.getNsURI());

        EPackage mindMap = TestMetamodels.load("MindMap");
        assertSame(mindMap, MetamodelPackages.flatView(mindMap));
    }

    // ==========================
    // Metamodels that extend Ecore and have derived features (SQL Model)
    // ==========================

    private static final EPackage SQL = TestMetamodels.load("223_005_096_sqlmodel--1175788558");

    private static EClass sqlClass(String name) {
        return (EClass) MetamodelPackages.classifier(SQL, name);
    }

    private static List<String> names(List<? extends EStructuralFeature> features) {
        return features.stream().map(EStructuralFeature::getName).toList();
    }

    /** ../../org.eclipse.emf.ecore/model/Ecore.ecore references resolve to the built-in Ecore. */
    @Test
    void resolvesReferencesToTheEcoreModelFile() {
        EClass sqlObject = sqlClass("SQLObject");
        assertSame(EcorePackage.Literals.ENAMED_ELEMENT, sqlObject.getESuperTypes().get(0));
        assertSame(EcorePackage.Literals.EBIG_INTEGER,
            sqlClass("IdentitySpecifier").getEStructuralFeature("startValue").getEType());
        assertSame(EcorePackage.Literals.EOBJECT,
            sqlClass("Dependency").getEStructuralFeature("targetEnd").getEType());
    }

    /** Features of Ecore supertypes are listed as the class's own; derived ones are left out. */
    @Test
    void listsTheFeaturesAModelCanSet() {
        EClass sqlObject = sqlClass("SQLObject");
        assertTrue(MetamodelPackages.superTypes(sqlObject).isEmpty());
        List<String> features = names(MetamodelPackages.features(sqlObject));
        assertEquals("name", features.get(0));
        assertFalse(features.contains("eAnnotations"), "references to Ecore's EAnnotation cannot be instantiated");

        List<String> table = names(MetamodelPackages.attributes(sqlClass("Table")));
        assertFalse(table.contains("insertable"));
        assertFalse(table.contains("updatable"));
        assertTrue(table.contains("selfRefColumnGeneration"));
        assertTrue(names(MetamodelPackages.references(sqlClass("Dependency"))).contains("targetEnd"));
    }

    @Test
    void formattersShowNeitherDerivedFeaturesNorUnresolvedTypes() {
        for (RepresentationFormat format : RepresentationFormat.values()) {
            if (format == RepresentationFormat.XML || format == RepresentationFormat.JAVA) continue;
            String text = FormatterFactory.from(format).create().format(SQL);
            assertFalse(text.contains("insertable"), format + " shows a derived attribute");
            assertFalse(text.contains("\"null\""), format + " shows an unresolved type");
        }
    }

    private static final String TABLE_JSON = """
        {"instances": [{"id": "t1", "type": "PersistentTable",
          "attributes": {"name": "customer", %s},
          "references": {"columns": [{"id": "c2", "type": "Column", "attributes": {"name": "id"}}]}}]}
        """;

    @Test
    void setsInheritedEcoreAttributesAndRejectsDerivedOnes() {
        RepresentationFormat json = RepresentationFormat.JSON;
        EObject table = ExtractorFactory.from(json).create().extract(TABLE_JSON.formatted("\"label\": \"t\""), SQL);
        assertEquals("customer", table.eGet(table.eClass().getEStructuralFeature("name")));

        RuntimeException e = assertThrows(RuntimeException.class, () -> ExtractorFactory.from(json).create()
            .extract(TABLE_JSON.formatted("\"insertable\": true"), SQL));
        String messages = e.getMessage() + " " + (e.getCause() == null ? "" : e.getCause().getMessage());
        assertTrue(messages.contains("'insertable'") && messages.contains("derived or read-only"), messages);
    }

}
