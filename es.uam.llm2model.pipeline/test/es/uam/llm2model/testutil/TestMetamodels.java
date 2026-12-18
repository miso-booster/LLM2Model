package es.uam.llm2model.testutil;

import java.io.File;
import java.util.Arrays;
import java.util.List;

import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;

import es.uam.llm2model.persistence.MetamodelPersistence;

/** Metamodels used by the tests: those of resources/metamodels and a small Library metamodel. */
public final class TestMetamodels {

    public static final String METAMODELS_FOLDER = "resources/metamodels/";

    private TestMetamodels() {
    }

    /** Names of the experiment metamodels (without extension), sorted. */
    public static List<String> names() {
        String[] files = new File(METAMODELS_FOLDER).list((dir, name) -> name.endsWith(".ecore"));
        if (files == null) throw new IllegalStateException("Run the tests from the project folder: " + METAMODELS_FOLDER + " not found");
        return Arrays.stream(files).map(f -> f.substring(0, f.length() - ".ecore".length())).sorted().toList();
    }

    /** Experiment metamodels without UML (which is large and uses types of other packages). */
    public static List<String> namesWithoutUml() {
        return names().stream().filter(n -> !n.equals("UML")).toList();
    }

    /** Loads an experiment metamodel from the classpath, as {@code ExperimentLauncher} does. */
    public static EPackage load(String name) {
        return MetamodelPersistence.loadEcore("metamodels/" + name + ".ecore");
    }

    /**
     * Library (name), Book (title, isbn, borrowedBy 0..1 Member) and Member (name,
     * borrowedBooks 0..* Book), contained by Library through books and members.
     */
    public static EPackage library() {
        EcoreFactory f = EcoreFactory.eINSTANCE;
        EPackage p = f.createEPackage();
        p.setName("Library");
        p.setNsURI("http://example.org/library");
        p.setNsPrefix("lib");
        EClass library = eClass(p, "Library"), book = eClass(p, "Book"), member = eClass(p, "Member");
        attribute(library, "name");
        attribute(book, "title");
        attribute(book, "isbn");
        attribute(member, "name");
        reference(library, "books", book, true, -1);
        reference(library, "members", member, true, -1);
        reference(book, "borrowedBy", member, false, 1);
        reference(member, "borrowedBooks", book, false, -1);
        return p;
    }

    /** Number of objects of a model: the root plus all the objects it contains. */
    public static int count(EObject root) {
        int[] n = { 1 };
        root.eAllContents().forEachRemaining(o -> n[0]++);
        return n[0];
    }

    private static EClass eClass(EPackage p, String name) {
        EClass c = EcoreFactory.eINSTANCE.createEClass();
        c.setName(name);
        p.getEClassifiers().add(c);
        return c;
    }

    private static void attribute(EClass c, String name) {
        EAttribute a = EcoreFactory.eINSTANCE.createEAttribute();
        a.setName(name);
        a.setEType(EcorePackage.Literals.ESTRING);
        c.getEStructuralFeatures().add(a);
    }

    private static void reference(EClass c, String name, EClass type, boolean containment, int upperBound) {
        EReference r = EcoreFactory.eINSTANCE.createEReference();
        r.setName(name);
        r.setEType(type);
        r.setContainment(containment);
        r.setUpperBound(upperBound);
        c.getEStructuralFeatures().add(r);
    }
}
