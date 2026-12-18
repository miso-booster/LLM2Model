package es.uam.llm2model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class ParallelismTest {

    private static final int LLMS = 2, METAMODELS = 3, FORMATS = 4, TEMPERATURES = 2, INSTANCES = 2, RUNS = 5;

    /** The number of lines of a plan: its calls at the same time. */
    private static int lines(Parallelism... marked) {
        Set<Parallelism> loops = marked.length == 0 ? Set.of() : EnumSet.of(marked[0], marked);
        Set<Object> lines = new HashSet<>();
        for (int llm = 0; llm < LLMS; llm++) {
            for (int metamodel = 0; metamodel < METAMODELS; metamodel++) {
                for (int format = 0; format < FORMATS; format++) {
                    for (int temperature = 0; temperature < TEMPERATURES; temperature++) {
                        for (int instances = 0; instances < INSTANCES; instances++) {
                            for (int run = 0; run < RUNS; run++) {
                                lines.add(Parallelism.line(loops, "l" + llm, "m" + metamodel, "f" + format, temperature, instances, run));
                            }
                        }
                    }
                }
            }
        }
        return lines.size();
    }

    @Test
    void withNothingMarkedThereIsASingleLine() {
        assertEquals(1, lines());
    }

    @Test
    void eachLoopHasOneLinePerValue() {
        assertEquals(LLMS, lines(Parallelism.LLMS));
        assertEquals(METAMODELS, lines(Parallelism.METAMODELS));
        assertEquals(FORMATS, lines(Parallelism.FORMATS));
        assertEquals(TEMPERATURES, lines(Parallelism.TEMPERATURES));
        assertEquals(INSTANCES, lines(Parallelism.INSTANCES));
        assertEquals(RUNS, lines(Parallelism.RUNS));
    }

    @Test
    void theMarkedLoopsCombine() {
        assertEquals(LLMS * FORMATS, lines(Parallelism.LLMS, Parallelism.FORMATS));
        assertEquals(FORMATS * RUNS, lines(Parallelism.FORMATS, Parallelism.RUNS));
        assertEquals(LLMS * METAMODELS * RUNS, lines(Parallelism.LLMS, Parallelism.METAMODELS, Parallelism.RUNS));
    }

    @Test
    void withEverythingMarkedEachRunIsALine() {
        assertEquals(LLMS * METAMODELS * FORMATS * TEMPERATURES * INSTANCES * RUNS, lines(Parallelism.values()));
    }

    @Test
    void theRunsOfALineShareTheMarkedValues() {
        Set<Parallelism> marked = EnumSet.of(Parallelism.LLMS, Parallelism.RUNS);
        assertEquals(Parallelism.line(marked, "l", "m1", "f1", 0.0, 10, 2), Parallelism.line(marked, "l", "m2", "f2", 0.5, 50, 2));
        assertNotEquals(Parallelism.line(marked, "l1", "m", "f", 0.0, 10, 2), Parallelism.line(marked, "l2", "m", "f", 0.0, 10, 2));
    }
}
