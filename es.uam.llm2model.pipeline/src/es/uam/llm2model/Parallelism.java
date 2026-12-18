package es.uam.llm2model;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * A loop of the plan whose LLM calls run in parallel. Each combination of the values of the marked
 * loops is a line of calls: the calls of a line run one after another and the lines run in parallel.
 */
public enum Parallelism {

    LLMS, METAMODELS, FORMATS, TEMPERATURES, INSTANCES, RUNS;

    /**
     * The line of a run: the runs with an equal value run one after another.
     *
     * @param marked the loops whose calls run in parallel
     * @param run    the number of the run in its configuration, from 0
     */
    public static Object line(Set<Parallelism> marked, Object llm, Object metamodel, Object format, double temperature, int instances, int run) {
        List<Object> line = new ArrayList<>();
        if (marked.contains(LLMS)) line.add(llm);
        if (marked.contains(METAMODELS)) line.add(metamodel);
        if (marked.contains(FORMATS)) line.add(format);
        if (marked.contains(TEMPERATURES)) line.add(temperature);
        if (marked.contains(INSTANCES)) line.add(instances);
        if (marked.contains(RUNS)) line.add(run);
        return line;
    }
}
