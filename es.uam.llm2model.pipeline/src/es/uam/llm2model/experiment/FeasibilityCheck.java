package es.uam.llm2model.experiment;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EcorePackage;

import es.uam.llm2model.pipeline.MetamodelPackages;

/**
 * Checks whether a model with the requested number of instances can exist for a metamodel,
 * respecting its cardinalities, and the approximate range of reference counts of such models.
 * <p>
 * The check uses a relaxation of the metamodel: it never reports a feasible request as infeasible,
 * and the range it gives contains every possible count.
 */
public final class FeasibilityCheck {

    /** Unbounded number of references (non-unique references without upper bound). */
    public static final int UNBOUNDED = -1;

    /**
     * The analysis of one request: the range of reference counts of models with exactly
     * {@code instances} instances (null when there is no such model; {@link #UNBOUNDED} when unlimited).
     */
    public record Result(int instances, int references, boolean instancesFeasible, boolean referencesFeasible,
            Integer lowerInstances, Integer higherInstances, Integer lowerReferences, Integer higherReferences,
            Integer minReferences, Integer maxReferences) {

        public boolean feasible() {
            return instancesFeasible && referencesFeasible;
        }

        /** A one-line description of the problem, or empty when the request is feasible. */
        public Optional<String> message() {
            if (feasible()) return Optional.empty();
            if (!instancesFeasible) {
                return Optional.of("no model can have exactly " + instances + " instances"
                        + nearest("instances", lowerInstances, higherInstances));
            }
            if (Integer.valueOf(0).equals(maxReferences)) {
                return Optional.of("no model with " + instances + " instances can have any non-containment reference"
                        + " (the metamodel has no settable cross references, or none its instances can hold)");
            }
            return Optional.of("no model with " + instances + " instances can have exactly " + references
                    + " references" + nearest("references", lowerReferences, higherReferences));
        }

        /** The approximate range of non-containment references of models with this number of instances. */
        public String rangeMessage() {
            if (!instancesFeasible) {
                return "no model can have exactly " + instances + " instances" + nearest("instances", lowerInstances, higherInstances);
            }
            return "with " + instances + " instances, the number of non-containment references possible is approximately "
                    + range(minReferences, maxReferences);
        }

        /** "between a and b", "exactly a" or "a or more". */
        public static String range(Integer min, Integer max) {
            if (max == UNBOUNDED) return min + " or more (no upper limit)";
            if (min.equals(max)) return "exactly " + min;
            return "between " + min + " and " + max;
        }

        private static String nearest(String what, Integer lower, Integer higher) {
            if (lower == null && higher == null) return "";
            List<String> values = new ArrayList<>();
            if (lower != null) values.add(String.valueOf(lower));
            if (higher != null) values.add(String.valueOf(higher));
            return " (nearest feasible numbers of " + what + ": " + String.join(" or ", values) + ")";
        }
    }

    /**
     * A reference that constrains the counts: a cross reference, or a containment with a lower
     * bound (mandatory children). upper is -1 when unbounded.
     */
    public record ReferenceInfo(String owner, String name, boolean containment, int lower, int upper, String type) {
        @Override
        public String toString() {
            return owner + "." + name + " [" + lower + ".." + (upper < 0 ? "*" : String.valueOf(upper)) + "] → " + type;
        }
    }

    /** Requests larger than this are not checked (the check would be too slow). */
    private static final int MAX_SIZE = 5000;

    private final List<EClass> classes = new ArrayList<>();
    private final Map<EClass, Integer> index = new HashMap<>();
    private final Map<EClass, List<EReference>> crossReferences = new HashMap<>();  // only for instantiable classes
    private final Map<EClass, List<Child>> children = new HashMap<>();
    private final Map<EClass, List<Mandatory>> mandatory = new HashMap<>();
    private final Set<EClass> recursive = new HashSet<>();  // classes that can need themselves as mandatory children

    /** A class that can be contained, with the upper bound of the containment (-1 = unbounded). */
    private record Child(EClass type, int upper) { }

    /** A containment with a lower bound: at least `lower` children of any of the types. */
    private record Mandatory(int lower, List<EClass> types) { }

    private FeasibilityCheck(EPackage metamodel) {
        for (EClassifier classifier : MetamodelPackages.allClassifiers(metamodel)) {
            if (classifier instanceof EClass c && !c.isAbstract() && !c.isInterface()) classes.add(c);
        }
        for (EClass c : classes) index.put(c, index.size());
        for (EClass c : classes) {
            boolean instantiable = true;
            List<EReference> cross = new ArrayList<>();
            List<Child> contained = new ArrayList<>();
            List<Mandatory> required = new ArrayList<>();
            for (EReference ref : c.getEAllReferences()) {
                if (!MetamodelPackages.isSettable(ref) || ref.isContainer()) continue;
                List<EClass> targets = concreteSubtypes(ref.getEReferenceType());
                if (ref.isContainment()) {
                    for (EClass t : targets) contained.add(new Child(t, ref.getUpperBound()));
                    if (MetamodelPackages.mustBeSet(ref)) required.add(new Mandatory(ref.getLowerBound(), targets));
                } else if (targets.isEmpty()) {
                    if (MetamodelPackages.mustBeSet(ref)) instantiable = false;
                } else if (MetamodelPackages.isCountedReference(ref)) {
                    cross.add(ref);
                }
            }
            if (instantiable) crossReferences.put(c, cross);
            children.put(c, contained);
            mandatory.put(c, required);
        }
        for (EClass c : classes) {
            if (needs(c).contains(c)) recursive.add(c);
        }
    }

    /** The classes an instance of c may need as mandatory children, directly or indirectly. */
    private Set<EClass> needs(EClass c) {
        Set<EClass> needed = new HashSet<>();
        Deque<EClass> pending = new ArrayDeque<>(List.of(c));
        while (!pending.isEmpty()) {
            for (Mandatory m : mandatory.get(pending.pop())) {
                for (EClass t : m.types()) {
                    if (needed.add(t)) pending.push(t);
                }
            }
        }
        return needed;
    }

    private List<EClass> concreteSubtypes(EClass type) {
        if (type == EcorePackage.Literals.EOBJECT) return classes;
        return classes.stream().filter(c -> MetamodelPackages.isKindOf(type, c)).toList();
    }

    /** Checks one request against the metamodel. */
    public static Result check(EPackage metamodel, int instances, int references) {
        return new FeasibilityCheck(metamodel).check(instances, references);
    }

    /** Problems of the requested (instances, references) pairs: one message per infeasible pair. */
    public static List<String> warnings(EPackage metamodel, String metamodelName, List<Integer> instances,
            List<Integer> references) {
        FeasibilityCheck checker = new FeasibilityCheck(metamodel);
        List<String> warnings = new ArrayList<>();
        for (int i = 0; i < Math.min(instances.size(), references.size()); i++) {
            int n = instances.get(i);
            int r = references.get(i);
            checker.check(n, r).message().ifPresent(m -> warnings.add(
                    metamodelName + " (" + n + " instances, " + r + " references): " + m));
        }
        return warnings;
    }

    /** One message per distinct number of instances with the approximate range of references. */
    public static List<String> ranges(EPackage metamodel, String metamodelName, List<Integer> instances) {
        FeasibilityCheck checker = new FeasibilityCheck(metamodel);
        List<String> ranges = new ArrayList<>();
        for (int n : new LinkedHashSet<>(instances)) {
            Result result = checker.check(n, 0);
            if (result.minReferences() != null || !result.instancesFeasible()) {
                ranges.add(metamodelName + ": " + result.rangeMessage());
            }
        }
        return ranges;
    }

    /** The analysis of every number of instances (references are not requested). */
    public static List<Result> ranges(EPackage metamodel, List<Integer> instances) {
        FeasibilityCheck checker = new FeasibilityCheck(metamodel);
        return instances.stream().map(n -> checker.check(n, 0)).toList();
    }

    /**
     * The references the analysis depends on: the counted cross references and the containments with a
     * lower bound.
     */
    public static List<ReferenceInfo> constrainingReferences(EPackage metamodel) {
        List<ReferenceInfo> references = new ArrayList<>();
        for (EClassifier classifier : MetamodelPackages.allClassifiers(metamodel)) {
            if (!(classifier instanceof EClass c)) continue;
            for (EReference ref : c.getEReferences()) {
                if (!MetamodelPackages.isSettable(ref) || ref.isContainer()) continue;
                if (ref.isContainment() ? ref.getLowerBound() == 0 : !MetamodelPackages.isCountedReference(ref)) continue;
                references.add(new ReferenceInfo(c.getName(), ref.getName(), ref.isContainment(),
                        ref.getLowerBound(), ref.getUpperBound(), ref.getEReferenceType().getName()));
            }
        }
        return references;
    }

    /** The minimum number of instances of a class in any model of {@code instances} instances. */
    public static int unavoidableInstances(EPackage metamodel, EClass eClass, int instances) {
        FeasibilityCheck checker = new FeasibilityCheck(metamodel);
        Integer target = checker.index.get(eClass);
        if (target == null) return 0;
        Options[] bundles = checker.bundles(checker.referenceRanges(instances), instances, -1);
        long unavoidable = instances;
        for (EClass root : checker.classes) {
            if (bundles[checker.index.get(root)] == null) continue;
            int[] counts = checker.maxCounts(root, bundles, instances);
            counts[checker.index.get(root)]++;
            long others = -counts[target];
            for (int count : counts) others += count;
            unavoidable = Math.min(unavoidable, instances - others);
            if (unavoidable <= 0) return 0;
        }
        return (int) unavoidable;
    }

    /** Reference range of an instance of each class: a unique reference names distinct objects. */
    private int[][] referenceRanges(int instances) {
        int[][] range = new int[classes.size()][];
        for (EClass c : classes) {
            if (crossReferences.containsKey(c)) range[index.get(c)] = referenceRange(c, instances);
        }
        return range;
    }

    private Result check(int instances, int references) {
        if (instances < 1 || references < 0 || instances > MAX_SIZE || references > MAX_SIZE) {
            return new Result(instances, references, true, true, null, null, null, null, null, null);
        }
        int[][] range = referenceRanges(instances);

        // The range of reference counts (and whether the size is possible) is cheap
        Options models = models(range, instances, -1, -1);
        if (!models.has(instances)) {
            Options larger = models(range, 2 * instances, -1, -1);
            Integer lower = null, higher = null;
            for (int s = instances - 1; s >= 1 && lower == null; s--) if (larger.has(s)) lower = s;
            for (int s = instances + 1; s <= 2 * instances && higher == null; s++) if (larger.has(s)) higher = s;
            return new Result(instances, references, false, false, lower, higher, null, null, null, null);
        }
        long minRefs = models.min[instances];
        long maxRefs = models.max[instances];
        Integer min = (int) Math.min(minRefs, Integer.MAX_VALUE);
        Integer max = maxRefs < 0 ? UNBOUNDED : (int) Math.min(maxRefs, Integer.MAX_VALUE);

        if (references < minRefs) {
            return new Result(instances, references, true, false, null, null, null, min, min, max);
        }
        if (maxRefs >= 0 && references > maxRefs) {
            return new Result(instances, references, true, false, null, null, max, null, min, max);
        }
        if (references == minRefs || references == maxRefs) {
            return new Result(instances, references, true, true, null, null, null, null, min, max);
        }

        // Inside the range: the exact reference counts tell whether this one is possible
        int cap = 2 * references + 64;
        Bits exact = models(range, instances, cap, references).refs[instances];
        if (exact.get(references)) {
            return new Result(instances, references, true, true, null, null, null, null, min, max);
        }
        Integer lower = null, higher = null;
        for (int r = references - 1; r >= 0 && lower == null; r--) if (exact.get(r)) lower = r;
        for (int r = references + 1; r <= cap && higher == null; r++) if (exact.get(r)) higher = r;
        return new Result(instances, references, true, false, null, null, lower, higher, min, max);
    }

    /**
     * The models of up to maxSize instances over every root. With refsCap >= 0, the exact reference
     * counts up to refsCap are also computed.
     */
    private Options models(int[][] range, int maxSize, int refsCap, int wanted) {
        Options[] bundles = bundles(range, maxSize, refsCap);
        Options all = new Options(maxSize, refsCap);
        Map<String, Options> free = new HashMap<>();
        Map<Long, Options> copies = new HashMap<>();
        for (EClass root : classes) {
            Options bundle = bundles[index.get(root)];
            if (bundle == null) continue;
            int[] maxCount = maxCounts(root, bundles, maxSize);
            Options others = free.computeIfAbsent(Arrays.toString(maxCount), k -> multisets(maxCount, bundles, maxSize, refsCap, copies));
            all.unionWith(bundle.plus(others));
            if (refsCap >= 0 && all.has(maxSize) && all.refs[maxSize].get(wanted)) break;
        }
        return all;
    }

    /**
     * bundles[c] = the (instances, references) of an instance of c with its mandatory children;
     * null when c cannot be instantiated in at most maxSize instances. Computed as a fixpoint.
     */
    private Options[] bundles(int[][] range, int maxSize, int refsCap) {
        Options[] bundles = new Options[classes.size()];
        boolean changed = true;
        while (changed) {
            changed = false;
            for (EClass c : classes) {
                if (!crossReferences.containsKey(c)) continue;
                int i = index.get(c);
                if (bundles[i] != null && (mandatory.get(c).isEmpty() || recursive.contains(c))) continue;
                Options bundle = Options.single(maxSize, refsCap, range[i][0], range[i][1]);
                for (Mandatory m : recursive.contains(c) ? List.<Mandatory>of() : mandatory.get(c)) {
                    Options child = new Options(maxSize, refsCap);
                    for (EClass t : m.types()) {
                        if (bundles[index.get(t)] != null) child.unionWith(bundles[index.get(t)]);
                    }
                    for (int k = 0; k < m.lower() && !bundle.isEmpty(); k++) bundle = bundle.plus(child);
                }
                if (bundle.isEmpty()) continue;
                if (bundles[i] == null || !bundle.sameAs(bundles[i])) {
                    bundles[i] = bundle;
                    changed = true;
                }
            }
        }
        return bundles;
    }

    /**
     * [min, max] references of an instance of the class in a model of `instances` instances
     * (max {@link #UNBOUNDED} for a non-unique reference without upper bound).
     */
    private int[] referenceRange(EClass c, int instances) {
        long min = 0;
        long max = 0;
        boolean unbounded = false;
        for (EReference ref : crossReferences.get(c)) {
            // a link of a reference that is its own opposite is held by both objects and counted once
            if (ref.getEOpposite() != ref && MetamodelPackages.mustBeSet(ref)) min += ref.getLowerBound();
            int upper = ref.getUpperBound();
            if (ref.isUnique()) {
                max += upper < 0 ? instances : Math.min(upper, instances);
            } else if (upper < 0) {
                unbounded = true;
            } else {
                max += upper;
            }
        }
        return new int[] { (int) Math.min(min, Integer.MAX_VALUE), unbounded ? UNBOUNDED : (int) Math.min(max, Integer.MAX_VALUE) };
    }

    /**
     * Upper bound of the number of instances of each class (index in {@link #classes}) that a
     * tree with this root can hold besides the root, capped at {@code cap}.
     */
    private int[] maxCounts(EClass root, Options[] bundles, int cap) {
        int rootIndex = index.get(root);
        // total[c] = instances of c in the tree, root included: the root plus, for every
        // containment of a class p that can hold c, its upper bound times the instances of p
        int[] total = new int[classes.size()];
        total[rootIndex] = 1;
        boolean changed = true;
        while (changed) {
            changed = false;
            long[] next = new long[classes.size()];
            next[rootIndex] = 1;
            for (int p = 0; p < classes.size(); p++) {
                if (total[p] == 0) continue;
                for (Child child : children.get(classes.get(p))) {
                    int c = index.get(child.type());
                    if (bundles[c] == null) continue;
                    next[c] = Math.min(cap, next[c] + (child.upper() < 0 ? cap : (long) child.upper() * total[p]));
                }
            }
            for (int c = 0; c < classes.size(); c++) {
                if (next[c] > total[c]) {
                    total[c] = (int) next[c];
                    changed = true;
                }
            }
        }
        total[rootIndex]--;
        return total;
    }

    /**
     * The multisets of bundles (each class at most maxCount times) of up to maxSize instances:
     * bounded knapsack by binary splitting, unbounded when maxCount >= maxSize.
     */
    private Options multisets(int[] maxCount, Options[] bundles, int maxSize, int refsCap, Map<Long, Options> copies) {
        Options reach = Options.nothing(maxSize, refsCap);
        for (int c = 0; c < classes.size(); c++) {
            int m = maxCount[c];
            Options bundle = bundles[c];
            if (m == 0 || bundle == null) continue;
            if (m >= maxSize) {
                reach.addUnbounded(bundle);
                continue;
            }
            for (int k = 1; m > 0; k *= 2) {
                int chunk = Math.min(k, m);
                m -= chunk;
                // the same chunks recur for every root: bundle repeated `chunk` times is computed once
                Options item = copies.computeIfAbsent(((long) c << 32) | chunk, key -> bundle.times(chunk));
                if (item.isEmpty()) break;
                reach.addOnce(item);
            }
        }
        return reach;
    }

    /**
     * Groups of objects by number of instances (0..maxSize): for each size, the range of
     * reference counts (max -1 = unbounded) and, when refsCap >= 0, the exact counts up to refsCap.
     */
    private static final class Options {
        private static final long NONE = Long.MIN_VALUE;

        final int maxSize;
        final int refsCap;
        final long[] min;
        final long[] max;
        final Bits[] refs;     // null without exact counts
        private int[] sizes;

        Options(int maxSize, int refsCap) {
            this.maxSize = maxSize;
            this.refsCap = refsCap;
            this.min = new long[maxSize + 1];
            this.max = new long[maxSize + 1];
            Arrays.fill(min, NONE);
            Arrays.fill(max, NONE);
            this.refs = refsCap >= 0 ? new Bits[maxSize + 1] : null;
        }

        /** One instance with between lo and hi references (hi -1 = unbounded). */
        static Options single(int maxSize, int refsCap, int lo, int hi) {
            Options result = new Options(maxSize, refsCap);
            if (maxSize < 1) return result;
            result.min[1] = lo;
            result.max[1] = hi;
            if (refsCap >= 0) {
                result.refs[1] = new Bits(refsCap);
                result.refs[1].set(0);
                result.refs[1] = result.refs[1].sumWithRange(lo, hi);
            }
            return result;
        }

        /** The empty group: no instances, no references. */
        static Options nothing(int maxSize, int refsCap) {
            Options result = new Options(maxSize, refsCap);
            result.min[0] = 0;
            result.max[0] = 0;
            if (refsCap >= 0) {
                result.refs[0] = new Bits(refsCap);
                result.refs[0].set(0);
            }
            return result;
        }

        boolean has(int size) {
            return size >= 0 && size <= maxSize && min[size] != NONE;
        }

        /** The sizes with some option, ascending (cached until a size is added). */
        int[] sizes() {
            if (sizes != null) return sizes;
            int count = 0;
            for (long m : min) if (m != NONE) count++;
            sizes = new int[count];
            for (int s = 0, i = 0; s <= maxSize; s++) if (min[s] != NONE) sizes[i++] = s;
            return sizes;
        }

        boolean isEmpty() {
            for (long m : min) if (m != NONE) return false;
            return true;
        }

        boolean sameAs(Options other) {
            if (!Arrays.equals(min, other.min) || !Arrays.equals(max, other.max)) return false;
            if (refs == null) return true;
            for (int s = 0; s <= maxSize; s++) {
                if (refs[s] == null ? other.refs[s] != null : !refs[s].sameAs(other.refs[s])) return false;
            }
            return true;
        }

        /** Adds the option (size, min, max, refs) to this group. */
        private void add(int size, long lo, long hi, Bits counts) {
            if (min[size] == NONE) {
                sizes = null;
                min[size] = lo;
                max[size] = hi;
                if (refs != null) refs[size] = counts;
                return;
            }
            min[size] = Math.min(min[size], lo);
            max[size] = max[size] < 0 || hi < 0 ? -1 : Math.max(max[size], hi);
            if (refs != null) refs[size].or(counts);
        }

        void unionWith(Options other) {
            for (int s = 0; s <= maxSize; s++) {
                if (other.has(s)) add(s, other.min[s], other.max[s], other.refs == null ? null : other.refs[s].copy());
            }
        }

        /** Both groups together (sizes added, beyond maxSize dropped). */
        Options plus(Options other) {
            Options result = new Options(maxSize, refsCap);
            int[] otherSizes = other.sizes();
            for (int a : sizes()) {
                for (int b : otherSizes) {
                    if (a + b > maxSize) break;
                    combineInto(result, a + b, a, other, b);
                }
            }
            return result;
        }

        private void combineInto(Options result, int size, int a, Options other, int b) {
            long hi = max[a] < 0 || other.max[b] < 0 ? -1 : max[a] + other.max[b];
            result.add(size, min[a] + other.min[b], hi, refs == null ? null : refs[a].plus(other.refs[b]));
        }

        /** This group repeated k times. */
        Options times(int k) {
            Options result = null;
            Options power = this;
            for (; k > 0; k >>= 1) {
                if ((k & 1) != 0) result = result == null ? power : result.plus(power);
                if (k > 1) power = power.plus(power);
            }
            return result;
        }

        /** Adds the item or not (0/1 knapsack, in place), by descending sizes. */
        void addOnce(Options item) {
            int[] itemSizes = item.sizes();
            for (int n = maxSize; n >= 1; n--) {
                for (int s : itemSizes) {
                    if (s > n) break;
                    if (s > 0 && has(n - s)) combineInto(this, n, n - s, item, s);
                }
            }
        }

        /** Adds any number of copies of the item (unbounded knapsack, in place). */
        void addUnbounded(Options item) {
            int[] itemSizes = item.sizes();
            if (refs == null) {
                // only the ranges: each option as an unbounded item, by ascending sizes
                for (int s : itemSizes) {
                    long lo = item.min[s];
                    long hi = item.max[s];
                    for (int n = s; n <= maxSize; n++) {
                        long prevMin = min[n - s];
                        if (prevMin == NONE) continue;
                        long newMax = max[n - s] < 0 || hi < 0 ? -1 : max[n - s] + hi;
                        if (min[n] == NONE) {
                            sizes = null;
                            min[n] = prevMin + lo;
                            max[n] = newMax;
                        } else {
                            min[n] = Math.min(min[n], prevMin + lo);
                            max[n] = max[n] < 0 || newMax < 0 ? -1 : Math.max(max[n], newMax);
                        }
                    }
                }
                return;
            }
            for (int n = 1; n <= maxSize; n++) {
                for (int s : itemSizes) {
                    if (s > n) break;
                    if (s > 0 && has(n - s)) combineInto(this, n, n - s, item, s);
                }
            }
        }
    }

    /** A fixed-size set of small non-negative integers. */
    private static final class Bits {
        private final int size;
        private final long[] words;

        Bits(int maxValue) {
            this.size = maxValue + 1;
            this.words = new long[(size + 63) / 64];
        }

        void set(int i) {
            if (i < size) words[i >> 6] |= 1L << (i & 63);
        }

        boolean get(int i) {
            return i >= 0 && i < size && (words[i >> 6] & (1L << (i & 63))) != 0;
        }

        boolean sameAs(Bits other) {
            return other != null && Arrays.equals(words, other.words);
        }

        Bits copy() {
            Bits result = new Bits(size - 1);
            System.arraycopy(words, 0, result.words, 0, words.length);
            return result;
        }

        void or(Bits other) {
            for (int i = 0; i < words.length; i++) words[i] |= other.words[i];
        }

        /** {x + y : x in this, y in other}, by the runs of consecutive values of other. */
        Bits plus(Bits other) {
            Bits result = null;
            for (int lo = other.nextSet(0); lo >= 0; ) {
                int hi = other.nextClear(lo) - 1;
                Bits sum = sumWithRange(lo, hi);
                if (result == null) result = sum;
                else result.or(sum);
                lo = other.nextSet(hi + 1);
            }
            return result == null ? new Bits(size - 1) : result;
        }

        /** The first value >= from in the set, or -1. */
        private int nextSet(int from) {
            if (from >= size) return -1;
            int w = from >> 6;
            long word = words[w] & (-1L << (from & 63));
            while (word == 0) {
                if (++w == words.length) return -1;
                word = words[w];
            }
            return (w << 6) + Long.numberOfTrailingZeros(word);
        }

        /** The first value >= from not in the set (size when all are). */
        private int nextClear(int from) {
            if (from >= size) return size;
            int w = from >> 6;
            long word = ~words[w] & (-1L << (from & 63));
            while (word == 0) {
                if (++w == words.length) return size;
                word = ~words[w];
            }
            return Math.min(size, (w << 6) + Long.numberOfTrailingZeros(word));
        }

        /** {x + d : x in this, lo <= d <= hi}; hi -1 means unbounded. Values beyond the size are dropped. */
        Bits sumWithRange(int lo, int hi) {
            Bits result = shifted(lo);
            int width = (hi < 0 ? size : Math.min(hi, size)) - lo;
            for (int covered = 1; covered <= width; ) {
                int step = Math.min(covered, width + 1 - covered);
                result.or(result.shifted(step));
                covered += step;
            }
            return result;
        }

        private Bits shifted(int shift) {
            Bits result = new Bits(size - 1);
            if (shift >= size) return result;
            int wordShift = shift >> 6;
            int bitShift = shift & 63;
            for (int i = words.length - 1; i >= wordShift; i--) {
                long value = words[i - wordShift] << bitShift;
                if (bitShift != 0 && i - wordShift - 1 >= 0) value |= words[i - wordShift - 1] >>> (64 - bitShift);
                result.words[i] = value;
            }
            int extra = result.words.length * 64 - size;
            if (extra > 0) result.words[result.words.length - 1] &= -1L >>> extra;
            return result;
        }
    }
}
