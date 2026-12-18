package es.uam.llm2model.testutil;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EEnum;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;

import es.uam.llm2model.pipeline.MetamodelPackages;

/**
 * Builds a dynamic model for any metamodel: a containment tree (up to 3 levels and 3 children per
 * containment, plus the required containments below) and cross references between its objects.
 */
public final class GenericModel {

    private GenericModel() {
    }

    public static EObject build(EPackage metamodel) {
        List<EObject> all = new ArrayList<>();
        EObject root = create(metamodel, rootClass(metamodel), 0, new HashSet<>(), all);
        int next = 0;
        for (EObject o : all) {
            for (EReference ref : o.eClass().getEAllReferences()) {
                if (ref.isContainment() || ref.isContainer() || ref.isDerived() || !ref.isChangeable()) continue;
                List<EObject> targets = all.stream().filter(t -> t != o && ref.getEReferenceType().isInstance(t)).toList();
                if (targets.isEmpty()) continue;
                EObject first = targets.get(next++ % targets.size());
                if (ref.isMany()) {
                    @SuppressWarnings("unchecked")
                    List<EObject> values = (List<EObject>) o.eGet(ref);
                    values.add(first);
                    EObject second = targets.get(next++ % targets.size());
                    if (second != first) values.add(second);
                } else {
                    o.eSet(ref, first);
                }
            }
        }
        return root;
    }

    /** Concrete classes of the metamodel that are compatible with the given type. */
    public static List<EClass> concreteSubtypes(EPackage metamodel, EClass type) {
        List<EClass> result = new ArrayList<>();
        for (EClassifier c : MetamodelPackages.allClassifiers(metamodel)) {
            if (c instanceof EClass k && !k.isAbstract() && !k.isInterface() && type.isSuperTypeOf(k)) result.add(k);
        }
        return result;
    }

    /** A concrete class that no containment reference can hold. */
    public static EClass rootClass(EPackage metamodel) {
        Set<EClass> contained = new HashSet<>();
        for (EClassifier c : MetamodelPackages.allClassifiers(metamodel)) {
            if (c instanceof EClass k) {
                for (EReference ref : k.getEAllContainments()) contained.addAll(concreteSubtypes(metamodel, ref.getEReferenceType()));
            }
        }
        for (EClassifier c : MetamodelPackages.allClassifiers(metamodel)) {
            if (c instanceof EClass k && !k.isAbstract() && !contained.contains(k)) return k;
        }
        // every class can be contained: the first one that only its own class can contain
        for (EClassifier c : MetamodelPackages.allClassifiers(metamodel)) {
            if (c instanceof EClass k && !k.isAbstract() && !containedByOthers(metamodel, k)) return k;
        }
        throw new IllegalStateException("No root class in " + metamodel.getName());
    }

    private static boolean containedByOthers(EPackage metamodel, EClass target) {
        for (EClassifier c : MetamodelPackages.allClassifiers(metamodel)) {
            if (!(c instanceof EClass k) || k == target) continue;
            for (EReference ref : k.getEAllContainments()) {
                if (ref.getEReferenceType().isSuperTypeOf(target)) return true;
            }
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private static EObject create(EPackage metamodel, EClass c, int depth, Set<EClass> path, List<EObject> all) {
        EObject o = MetamodelPackages.create(c);
        all.add(o);
        for (EAttribute a : c.getEAllAttributes()) {
            if (a.isDerived() || !a.isChangeable()) continue;
            if (a.isMany()) {
                ((List<Object>) o.eGet(a)).addAll(manyValues(a, all.size()));
                continue;
            }
            if (a.getEAttributeType() instanceof EEnum e) {
                // the last literal, so the value is not the default
                o.eSet(a, e.getELiterals().get(e.getELiterals().size() - 1).getInstance());
                continue;
            }
            switch (a.getEAttributeType().getName()) {
                case "EString" -> o.eSet(a, a.getName() + " " + all.size() + (all.size() % 3 == 0 ? ", with \"quotes\" & <xml>" : ""));
                case "EInt" -> o.eSet(a, all.size());
                case "EBoolean" -> o.eSet(a, all.size() % 2 == 0);
                case "EDouble" -> o.eSet(a, all.size() + 0.5);
                default -> {
                    // other data types (ELong, XMLType#Int, XMLType#Boolean...) by their Java class
                    Object value = valueFor(a.getEAttributeType().getInstanceClass(), all.size());
                    if (value != null) o.eSet(a, value);
                }
            }
        }
        Set<EClass> nextPath = new HashSet<>(path);
        nextPath.add(c);
        // Below depth 3 only the required containments are filled, with one object each;
        // classes already on the path are skipped, so the tree is finite
        for (EReference ref : c.getEAllContainments()) {
            if (depth >= 3 && ref.getLowerBound() == 0) continue;
            List<EClass> candidates = concreteSubtypes(metamodel, ref.getEReferenceType());
            candidates.removeIf(nextPath::contains);
            // a required containment whose only types are on the path repeats one of them
            // (its own required containments then pick types off the path), up to depth 8
            if (candidates.isEmpty() && ref.getLowerBound() > 0 && depth < 8) {
                candidates = concreteSubtypes(metamodel, ref.getEReferenceType());
            }
            int count = depth >= 3 ? 1 : (ref.isMany() ? 3 : 1);
            for (EClass child : candidates.subList(0, Math.min(count, candidates.size()))) {
                EObject value = create(metamodel, child, depth + 1, nextPath, all);
                if (ref.isMany()) ((List<EObject>) o.eGet(ref)).add(value);
                else o.eSet(ref, value);
            }
        }
        return o;
    }

    /** A value of the given Java class (null for unsupported classes). */
    private static Object valueFor(Class<?> c, int n) {
        if (c == null) return null;
        if (c == String.class) return "text " + n;
        if (c == int.class || c == Integer.class) return n;
        if (c == long.class || c == Long.class) return 1000L + n;
        if (c == boolean.class || c == Boolean.class) return n % 2 == 0;
        if (c == double.class || c == Double.class) return n + 0.5;
        if (c == float.class || c == Float.class) return n + 0.5f;
        return null;
    }

    /** Two distinct values for a multi-valued attribute (empty for unsupported types). */
    private static List<Object> manyValues(EAttribute a, int n) {
        return switch (a.getEAttributeType().getName()) {
            case "EString" -> List.of(a.getName() + " a" + n, a.getName() + " \"b\" <" + n + ">");
            case "EInt" -> List.of(n, n + 1);
            case "EBoolean" -> List.of(true, false);
            case "EDouble" -> List.of(n + 0.5, n + 1.5);
            default -> List.of();
        };
    }
}
