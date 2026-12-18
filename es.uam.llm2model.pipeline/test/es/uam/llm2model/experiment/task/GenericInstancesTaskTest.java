package es.uam.llm2model.experiment.task;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GenericInstancesTaskTest {

    @Test
    void bothModesCountOneContainmentTreeWithoutAskingForAHiddenPlan() {
        for (String task : new String[] {
                new GenericInstancesTask(40).build(), new GenericInstancesTask(40, 5).build() }) {
            assertFalse(task.contains("{{"), task);
            assertTrue(task.contains("1 top-level object and 39 contained\n  objects"), task);
            assertTrue(task.contains("each inside exactly one container"), task);
            assertTrue(task.contains("feature named \"root\""), task);
            assertTrue(task.contains("Number the objects from 1 to 40 in output order and stop at 40"), task);
            assertTrue(task.contains("without skipping or restarting per class"), task);
            assertFalse(task.toLowerCase().contains("plan"), task);
            assertFalse(task.toLowerCase().contains("verify"), task);
            assertTrue(task.contains("including forward references"), task);
            assertTrue(task.contains("Respect the bounds of all settable features"), task);
        }
    }

    @Test
    void bothModesAskForVarietyAndHalfOfTheOptionalAttributes() {
        for (String task : new String[] {
                new GenericInstancesTask(40).build(), new GenericInstancesTask(40, 5).build() }) {
            assertTrue(task.contains("If the metamodel has more than 40, use 40\n  different classes, one instance each, taking the first that fit"), task);
            assertTrue(task.contains("Otherwise use every class,\n  with counts as even as containment allows"), task);
            assertTrue(task.contains("across as many containment references"), task);
            assertTrue(task.contains("least half (rounded up) of its settable non-boolean attributes with lowerBound 0"), task);
            assertTrue(task.contains("assume 0 or empty\n  text"), task);
            assertTrue(task.contains("Set every settable boolean at random"), task);
            assertTrue(task.contains("Never put these numbers in names"), task);
        }
    }

    @Test
    void coverageModeFillsHalfOfTheOptionalCrossReferencesWithoutAQuota() {
        String task = new GenericInstancesTask(20).build();
        assertTrue(task.contains("not\n  containment or container"), task);
        assertTrue(task.contains("fill at least half (rounded up)"), task);
        assertTrue(task.contains("more where capacity allows"), task);
        assertTrue(task.contains("Keep the instance\n  count fixed"), task);
        assertFalse(task.contains("cross-reference links, required links first"), task);
    }

    @Test
    void countedModeUsesAnExactQuotaAndCountsOppositesOnce() {
        String task = new GenericInstancesTask(20, 5).build();
        assertTrue(task.contains("Generate exactly 5 cross-reference links"), task);
        assertTrue(task.contains("count each eOpposite pair once"), task);
        assertFalse(task.contains("fill at least half"), task);
    }
}
