package es.uam.llm2model.experiment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import es.uam.llm2model.testutil.TestMetamodels;

class FeasibilityCheckTest {

    /** ProcessModelling: only FlowEdge.input/output [1..1] are cross references, so the count is even. */
    @Test
    void processModellingNeedsAnEvenNumberOfReferences() {
        FeasibilityCheck.Result result = FeasibilityCheck.check(TestMetamodels.load("ProcessModelling"), 20, 19);
        assertTrue(result.instancesFeasible());
        assertFalse(result.referencesFeasible());
        assertEquals(18, result.lowerReferences());
        assertEquals(20, result.higherReferences());
        assertTrue(result.message().orElseThrow().contains("18 or 20"), result.message().orElseThrow());

        assertTrue(FeasibilityCheck.check(TestMetamodels.load("ProcessModelling"), 20, 18).feasible());
    }

    /** With 20 instances at most 19 are FlowEdges: at most 38 references. */
    @Test
    void tooManyReferencesAreReported() {
        FeasibilityCheck.Result result = FeasibilityCheck.check(TestMetamodels.load("ProcessModelling"), 20, 40);
        assertFalse(result.referencesFeasible());
        assertEquals(38, result.lowerReferences());
    }

    /** ProcessModelling with 20 instances: from 0 (no edges) to 38 (19 edges) references. */
    @Test
    void reportsTheRangeOfReferences() {
        FeasibilityCheck.Result result = FeasibilityCheck.check(TestMetamodels.load("ProcessModelling"), 20, 19);
        assertEquals(0, result.minReferences());
        assertEquals(38, result.maxReferences());
        assertEquals("with 20 instances, the number of non-containment references possible is approximately between 0 and 38",
                result.rangeMessage());
    }

    /** A unique unbounded reference (MindMap's relatedTo) names at most as many objects as the model has. */
    @Test
    void uniqueReferencesAreBoundedByTheNumberOfInstances() {
        FeasibilityCheck.Result result = FeasibilityCheck.check(TestMetamodels.load("MindMap"), 10, 0);
        assertEquals(0, result.minReferences());
        assertEquals(100, result.maxReferences());
    }

    /** Wizards: with 20 instances, between 0 and 19 references. */
    @Test
    void rangesListEveryDistinctNumberOfInstances() {
        List<String> ranges = FeasibilityCheck.ranges(TestMetamodels.load("Wizards"), "Wizards", List.of(20, 20, 300));
        assertEquals(2, ranges.size(), ranges.toString());
        assertEquals("Wizards: with 20 instances, the number of non-containment references possible is approximately between 0 and 19",
                ranges.get(0));
    }

    /** Mandatory children come with their parent: 2 Wizards instances can only be a Page and its button. */
    @Test
    void mandatoryChildrenAreCounted() {
        FeasibilityCheck.Result result = FeasibilityCheck.check(TestMetamodels.load("Wizards"), 2, 2);
        assertFalse(result.referencesFeasible());
        assertEquals(0, result.minReferences());
        assertEquals(1, result.maxReferences());
        assertEquals(1, result.lowerReferences());
    }

    @Test
    void constrainingReferencesListCrossReferencesAndMandatoryContainments() {
        List<String> references = FeasibilityCheck.constrainingReferences(TestMetamodels.load("Wizards")).stream()
                .map(Object::toString).toList();
        assertTrue(references.contains("Wizard.pages [1..*] → Page"), references.toString());
        assertTrue(references.contains("NavigateButton.toPage [1..1] → Page"), references.toString());
        assertFalse(references.stream().anyMatch(r -> r.startsWith("Page.wizard")), references.toString());
    }

    /** PetriNet: only the Arc ends of the opposite references count, so the number of references is even. */
    @Test
    void oppositeReferencesAreCountedOnce() {
        var petriNet = TestMetamodels.load("307_007_025_PetriNet--1022445456");
        FeasibilityCheck.Result result = FeasibilityCheck.check(petriNet, 20, 19);
        assertFalse(result.referencesFeasible());
        assertEquals(0, result.minReferences());
        assertEquals(38, result.maxReferences());

        List<String> references = FeasibilityCheck.constrainingReferences(petriNet).stream().map(Object::toString).toList();
        assertTrue(references.contains("Arc.source [1..1] → Node"), references.toString());
        assertFalse(references.stream().anyMatch(r -> r.startsWith("Node.outgoings")), references.toString());
    }

    @Test
    void usualRequestsAreFeasible() {
        assertTrue(FeasibilityCheck.check(TestMetamodels.load("MindMap"), 20, 19).feasible());
        assertTrue(FeasibilityCheck.check(TestMetamodels.load("Adapters"), 20, 19).feasible());
    }

    @Test
    void warningsNameTheMetamodelAndThePair() {
        List<String> warnings = FeasibilityCheck.warnings(TestMetamodels.load("ProcessModelling"), "ProcessModelling",
                List.of(20, 20), List.of(18, 19));
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).startsWith("ProcessModelling (20 instances, 19 references)"), warnings.get(0));
    }

    /** Every test metamodel is checked quickly, also with the large sizes used in the experiments. */
    @Test
    void allMetamodelsAreCheckedQuickly() {
        for (String name : TestMetamodels.names()) {
            var metamodel = TestMetamodels.load(name);
            for (int[] pair : new int[][] { { 20, 19 }, { 300, 299 }, { 600, 599 } }) {
                long start = System.nanoTime();
                FeasibilityCheck.Result result = FeasibilityCheck.check(metamodel, pair[0], pair[1]);
                long ms = (System.nanoTime() - start) / 1_000_000;
                System.out.println(name + " " + pair[0] + "/" + pair[1] + ": " + ms + " ms "
                        + result.message().orElse("feasible"));
                assertTrue(ms < 10_000, name + " took " + ms + " ms");
            }
        }
    }
}
