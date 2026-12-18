package es.uam.llm2model.pipeline;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EFactory;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.impl.EFactoryImpl;
import org.eclipse.emf.ecore.impl.EPackageImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;

/**
 * Access to a metamodel with all its subpackages. Classes are referred to by their simple name, so
 * classifier names must be unique across the packages.
 */
public final class MetamodelPackages {

    private MetamodelPackages() {
    }

    /** The root package followed by all its subpackages, depth first. */
    public static List<EPackage> allPackages(EPackage root) {
        List<EPackage> packages = new ArrayList<>();
        addPackages(root, packages);
        return packages;
    }

    private static void addPackages(EPackage ePackage, List<EPackage> packages) {
        packages.add(ePackage);
        for (EPackage sub : ePackage.getESubpackages()) {
            addPackages(sub, packages);
        }
    }

    /** All classifiers of the root package and its subpackages. */
    public static List<EClassifier> allClassifiers(EPackage root) {
        List<EClassifier> classifiers = new ArrayList<>();
        for (EPackage ePackage : allPackages(root)) {
            classifiers.addAll(ePackage.getEClassifiers());
        }
        return classifiers;
    }

    /**
     * The classifier with the given name in any package of the metamodel, or null.
     *
     * @throws RuntimeException if several packages define a classifier with that name
     */
    public static EClassifier classifier(EPackage root, String name) {
        EClassifier found = null;
        for (EPackage ePackage : allPackages(root)) {
            EClassifier classifier = ePackage.getEClassifier(name);
            if (classifier == null) continue;
            if (found != null) {
                throw new RuntimeException("Ambiguous classifier name '" + name + "': defined in packages "
                        + found.getEPackage().getName() + " and " + ePackage.getName());
            }
            found = classifier;
        }
        return found;
    }

    /** The root package of the metamodel that defines the classifier. */
    public static EPackage rootOf(EClassifier classifier) {
        EPackage ePackage = classifier.getEPackage();
        while (ePackage != null && ePackage.getESuperPackage() != null) {
            ePackage = ePackage.getESuperPackage();
        }
        return ePackage;
    }

    /** True if a model can set the feature: it is neither derived nor read-only. */
    public static boolean isSettable(EStructuralFeature feature) {
        return feature.isChangeable() && !feature.isDerived();
    }

    /**
     * Whether the values of the reference count as cross references of a model. Of two opposite cross
     * references only one end counts: the settable one, else the one with the higher lower bound, else the
     * one with the lower upper bound, else the first by class and reference name.
     */
    public static boolean isCountedReference(EReference reference) {
        if (reference.isContainment() || reference.isContainer()) return false;
        EReference opposite = reference.getEOpposite();
        if (opposite == null || opposite == reference) return true;
        if (isSettable(reference) != isSettable(opposite)) return isSettable(reference);
        if (reference.getLowerBound() != opposite.getLowerBound()) {
            return reference.getLowerBound() > opposite.getLowerBound();
        }
        long upper = reference.getUpperBound() < 0 ? Long.MAX_VALUE : reference.getUpperBound();
        long oppositeUpper = opposite.getUpperBound() < 0 ? Long.MAX_VALUE : opposite.getUpperBound();
        if (upper != oppositeUpper) return upper < oppositeUpper;
        int byClass = reference.getEContainingClass().getName().compareTo(opposite.getEContainingClass().getName());
        if (byClass != 0) return byClass < 0;
        return reference.getName().compareTo(opposite.getName()) < 0;
    }

    /** Fails if the feature cannot be set, because it is derived or read-only. */
    public static void checkSettable(EStructuralFeature feature, EClass owner) {
        if (!isSettable(feature)) {
            throw new RuntimeException("Feature '" + feature.getName() + "' of class " + owner.getName()
                    + " is derived or read-only and cannot be set");
        }
    }

    /**
     * Whether a feature must have a value in a model: it is required, settable and not transient, and it
     * is not a container reference.
     */
    public static boolean mustBeSet(EStructuralFeature feature) {
        return feature.isRequired() && isSettable(feature) && !feature.isTransient()
                && !(feature instanceof EReference reference && reference.isContainer());
    }

    /**
     * The metamodel shown to an LLM: a copy without the settable transient features and the classes only
     * they lead to. Models are always validated against the original metamodel.
     */
    public static EPackage withoutTransientFeatures(EPackage root) {
        if (transientFeatures(root).isEmpty()) return root;
        EPackage view = EcoreUtil.copy(root);
        List<EStructuralFeature> hidden = transientFeatures(view);
        // a container reference does not lead to its target: that is how a root class is reached
        Set<EClass> targets = new LinkedHashSet<>();
        for (EStructuralFeature feature : hidden) {
            if (feature instanceof EReference reference && !reference.isContainer()) {
                targets.add(reference.getEReferenceType());
            }
        }
        hidden.forEach(EcoreUtil::delete);	// also from the eOpposite of the other end
        targets.stream().filter(target -> isUnused(target, view)).toList().forEach(EcoreUtil::delete);
        return view;
    }

    /** Whether the class is concrete, without subclasses, and no reference can hold its objects. */
    private static boolean isUnused(EClass target, EPackage root) {
        if (target.isAbstract() || target.isInterface()) return false;
        for (EClassifier classifier : allClassifiers(root)) {
            if (!(classifier instanceof EClass eClass)) continue;
            if (eClass.getEAllSuperTypes().contains(target)) return false;
            for (EReference reference : eClass.getEReferences()) {
                if (reference.getEReferenceType().isSuperTypeOf(target)) return false;
            }
        }
        return true;
    }

    private static List<EStructuralFeature> transientFeatures(EPackage root) {
        List<EStructuralFeature> features = new ArrayList<>();
        for (EClassifier classifier : allClassifiers(root)) {
            if (classifier instanceof EClass eClass) {
                eClass.getEStructuralFeatures().stream()
                        .filter(feature -> feature.isTransient() && isSettable(feature))
                        .forEach(features::add);
            }
        }
        return features;
    }

    /** Whether an object of the class can be the value of a reference of the type (any class is an EObject). */
    public static boolean isKindOf(EClass type, EClass eClass) {
        return type.isSuperTypeOf(eClass)
                || ("EObject".equals(type.getName()) && EcorePackage.eNS_URI.equals(type.getEPackage().getNsURI()));
    }

    /** Fails with a clear message if the target is not an instance of the reference's type. */
    public static void checkReferenceType(EObject source, EReference reference, EObject target) {
        if (!isKindOf(reference.getEReferenceType(), target.eClass())) {
            throw new RuntimeException("Reference '" + reference.getName() + "' of class " + source.eClass().getName()
                    + " expects " + reference.getEReferenceType().getName() + ", but the target is a " + target.eClass().getName());
        }
    }

    /** Fails unless the target of an explicit container reference is the object's direct container. */
    public static void checkContainer(EObject source, EReference reference, EObject target) {
        if (source.eContainer() != target) {
            throw new RuntimeException("Container reference '" + reference.getName() + "' of class " + source.eClass().getName()
                    + " must name the object's direct container ("
                    + (source.eContainer() == null ? "it has none" : "a " + source.eContainer().eClass().getName())
                    + "), but it names another object, a " + target.eClass().getName()
                    + " (container references follow containment; they can be omitted)");
        }
    }

    /** Fails if the target of a containment already has another container. */
    public static void checkContainedOnce(EObject source, EReference reference, EObject target) {
        EObject container = target.eContainer();
        if (container != null && (container != source || target.eContainmentFeature() != reference)) {
            throw new RuntimeException("A " + target.eClass().getName() + " is contained more than once: in '"
                    + target.eContainmentFeature().getName() + "' of a " + container.eClass().getName()
                    + " and in '" + reference.getName() + "' of a " + source.eClass().getName()
                    + " (an object has exactly one container)");
        }
    }

    /**
     * Fails if an object of the model is outside the containment tree of its root.
     *
     * @param objects the objects of the model, by their name in it
     */
    public static void checkAllContained(EObject root, java.util.Map<String, EObject> objects) {
        List<String> outside = objects.entrySet().stream()
                .filter(e -> !org.eclipse.emf.ecore.util.EcoreUtil.isAncestor(root, e.getValue()))
                .map(java.util.Map.Entry::getKey).toList();
        if (!outside.isEmpty()) throw notContained(root, outside);
    }

    /** The error of a model with several top-level objects. */
    public static RuntimeException notContained(EObject root, List<String> outside) {
        return new RuntimeException("The model must have a single top-level object (a " + root.eClass().getName() + "), but "
                + outside.size() + " other object(s) are not contained in it: "
                + String.join(", ", outside.subList(0, Math.min(5, outside.size()))) + (outside.size() > 5 ? ", ..." : "")
                + " (every instance must be in the containment tree)");
    }

    /**
     * Sets (or adds to) a reference of a model being extracted. A container reference is never set: if
     * given, it must name the object's direct container. Call it for container references once the
     * containment tree is complete.
     */
    @SuppressWarnings("unchecked")
    public static void setReference(EObject source, EReference reference, EObject target) {
        checkSettable(reference, source.eClass());
        checkReferenceType(source, reference, target);
        if (reference.isContainer()) {
            checkContainer(source, reference, target);
            return;
        }
        if (reference.isContainment()) checkContainedOnce(source, reference, target);
        if (reference.isMany()) {
            List<EObject> values = (List<EObject>) source.eGet(reference);
            if (!values.contains(target)) values.add(target);
        } else {
            source.eSet(reference, target);
        }
    }

    // ==========================
    // Class structure shown to the LLM
    // ==========================

    /** The supertypes of the class defined in its own metamodel. */
    public static List<EClass> superTypes(EClass eClass) {
        List<EClass> result = new ArrayList<>();
        for (EClass superType : eClass.getESuperTypes()) {
            if (rootOf(superType) == rootOf(eClass)) result.add(superType);
        }
        return result;
    }

    /**
     * The features of the class that a model can set, in declaration order, including those inherited from
     * other metamodels. Derived and read-only features, and references to classes of other metamodels
     * (except EObject), are left out.
     */
    public static List<EStructuralFeature> features(EClass eClass) {
        List<EStructuralFeature> candidates = new ArrayList<>();
        for (EClass superType : eClass.getESuperTypes()) {
            if (rootOf(superType) != rootOf(eClass)) candidates.addAll(superType.getEAllStructuralFeatures());
        }
        candidates.addAll(eClass.getEStructuralFeatures());
        List<EStructuralFeature> result = new ArrayList<>();
        for (EStructuralFeature feature : candidates) {
            if (!isSettable(feature) || result.contains(feature)) continue;
            if (feature instanceof EReference ref && !referable(ref.getEReferenceType(), eClass)) continue;
            result.add(feature);
        }
        return result;
    }

    private static boolean referable(EClass type, EClass owner) {
        return type == EcorePackage.Literals.EOBJECT || rootOf(type) == rootOf(owner);
    }

    /** The attributes of {@link #features(EClass)}. */
    public static List<EAttribute> attributes(EClass eClass) {
        List<EAttribute> result = new ArrayList<>();
        for (EStructuralFeature feature : features(eClass)) {
            if (feature instanceof EAttribute attribute) result.add(attribute);
        }
        return result;
    }

    /** The references of {@link #features(EClass)}. */
    public static List<EReference> references(EClass eClass) {
        List<EReference> result = new ArrayList<>();
        for (EStructuralFeature feature : features(eClass)) {
            if (feature instanceof EReference reference) result.add(reference);
        }
        return result;
    }

    /** Creates an instance with the factory of the package that defines the class. */
    public static EObject create(EClass eClass) {
        return eClass.getEPackage().getEFactoryInstance().create(eClass);
    }

    /**
     * Registers the root package and every subpackage under its nsURI. In the global registry, Ecore's
     * nsURI and generated packages are not replaced.
     */
    public static void register(EPackage.Registry registry, EPackage root) {
        for (EPackage ePackage : allPackages(root)) {
            String nsURI = ePackage.getNsURI();
            if (nsURI == null) continue;
            if (registry == EPackage.Registry.INSTANCE && (EcorePackage.eNS_URI.equals(nsURI)
                    || registry.get(nsURI) instanceof EPackage registered && registered.getClass() != EPackageImpl.class)) continue;
            registry.put(nsURI, ePackage);
        }
    }

    /**
     * Lets the packages create instances of classes that extend a generated class of another metamodel,
     * as plain dynamic objects. Generated factories are not changed.
     */
    public static void allowGeneratedSuperTypes(EPackage root) {
        for (EPackage ePackage : allPackages(root)) {
            if (ePackage.getEFactoryInstance().getClass() != EFactoryImpl.class) continue;
            ePackage.setEFactoryInstance(new EFactoryImpl() {
                @Override
                public EObject create(EClass eClass) {
                    try {
                        return super.create(eClass);
                    } catch (IllegalArgumentException e) {
                        if (eClass.getEPackage() != getEPackage() || eClass.isAbstract() || eClass.isInterface()) throw e;
                        return basicCreate(eClass);
                    }
                }
            });
        }
    }

    /**
     * A view of the metamodel for code that only knows the root package (the Java format): it finds
     * classifiers of any subpackage and creates objects with the factory of their package. Without
     * subpackages, the root package itself is returned.
     */
    public static EPackage flatView(EPackage root) {
        if (root.getESubpackages().isEmpty()) {
            return root;
        }
        EPackageImpl view = new EPackageImpl() {
            @Override
            public EClassifier getEClassifier(String name) {
                return classifier(root, name);
            }
        };
        view.setName(root.getName());
        view.setNsURI(root.getNsURI());
        view.setNsPrefix(root.getNsPrefix());
        EFactory factory = new EFactoryImpl() {
            @Override
            public EObject create(EClass eClass) {
                return MetamodelPackages.create(eClass);
            }
        };
        view.setEFactoryInstance(factory);
        return view;
    }
}
