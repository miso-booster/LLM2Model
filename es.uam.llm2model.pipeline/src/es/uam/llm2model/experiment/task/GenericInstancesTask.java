package es.uam.llm2model.experiment.task;

import java.util.Objects;

/** The task requirements given to an LLM to generate an EMF model with a number of instances. */
public class GenericInstancesTask implements Task {

	/** Instead of a number of references: as many as possible, with at least their lower bounds. */
	public static final int ANY_REFERENCES = -1;

	private final int instances;
	private final int references;

	public GenericInstancesTask(int instances, int references) {
		if (instances <= 0)
			throw new IllegalArgumentException("instances must be > 0");
		if (references < 0)
			throw new IllegalArgumentException("references must be >= 0");

		this.instances = instances;
		this.references = references;
	}

	/** A task that only fixes the number of instances: it asks for as many references as possible. */
	public GenericInstancesTask(int instances) {
		if (instances <= 0)
			throw new IllegalArgumentException("instances must be > 0");

		this.instances = instances;
		this.references = ANY_REFERENCES;
	}

	public int getInstances() {
		return instances;
	}

	public int getReferences() {
		return references;
	}

	/**
	 * Builds the full task instruction block to be injected into the LLM prompt.
	 */
	@Override
	public String build() {
		return (COMMON_TASK + (references == ANY_REFERENCES ? ALL_POSSIBLE_TASK : COUNTED_TASK))
			.replace("{{instances}}", String.valueOf(instances))
			.replace("{{nonRootInstances}}", String.valueOf(instances - 1))
			.replace("{{references}}", String.valueOf(references));
	}

	private static final String COMMON_TASK = """
		- Generate exactly {{instances}} EClass instances: 1 top-level object and {{nonRootInstances}} contained
		  objects at any depth, each inside exactly one container. Count every object, including one in a
		  feature named "root". Cross-references do not place objects in the tree.
		- Number the objects from 1 to {{instances}} in output order and stop at {{instances}},
		  without skipping or restarting per class. Where the format supports identifiers, end each
		  object's unique identifier in its number and use them as targets, including forward references.
		  Never put these numbers in names, labels or descriptions.
		- Respect the bounds of all settable features, including inherited ones and opposite ends.
		  Required contained objects count toward the total. Skip derived and unchangeable features;
		  containment sets the inverse container links.
		- Classes: use only concrete classes. If the metamodel has more than {{instances}}, use {{instances}}
		  different classes, one instance each, taking the first that fit. Otherwise use every class,
		  with counts as even as containment allows. Do not favour simple classes.
		- Spread contained objects across as many containment references as possible.
		- Attributes: in each object, give realistic values, not placeholders such as "Object 2", to at
		  least half (rounded up) of its settable non-boolean attributes with lowerBound 0, including
		  inherited ones. A value equal to the default does not count; if none is shown, assume 0 or empty
		  text. Set every settable boolean at random.
		- Output only the model, without extra blocks or repeated keys.
		""";

	private static final String ALL_POSSIBLE_TASK = """
		- Set required cross-references first. In each object, also fill at least half (rounded up), and
		  more where capacity allows, of the optional cross-references (lowerBound 0, settable, not
		  containment or container, including inherited) that have a compatible target. Keep the instance
		  count fixed.
		- Link distinct objects, never repeating a target within a reference. Different references may
		  link the same objects if their meanings differ. An eOpposite link fills both ends.
		""";

	private static final String COUNTED_TASK = """
		- Generate exactly {{references}} cross-reference links, required links first. Count each target
		  separately, exclude containment and container links, and count each eOpposite pair once.
		- Link distinct objects and use at most one semantic edge per ordered pair. Avoid reverse links
		  unless the metamodel gives them distinct meanings or defines them as opposite ends.
		""";

	@Override
	public String toString() {
		return "GenerationTaskRequirements{" + "instances=" + instances + ", references=" + references + '}';
	}

	@Override
	public boolean equals(Object o) {
		if (this == o)
			return true;
		if (!(o instanceof GenericInstancesTask))
			return false;
		GenericInstancesTask that = (GenericInstancesTask) o;
		return instances == that.instances && references == that.references;
	}

	@Override
	public int hashCode() {
		return Objects.hash(instances, references);
	}
}
