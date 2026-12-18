package es.uam.llm2model.pipeline.format;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.junit.jupiter.api.Test;

import es.uam.llm2model.pipeline.extractor.ExtractorFactory;
import es.uam.llm2model.pipeline.format.validator.FormatValidatorFactory;
import es.uam.llm2model.testutil.TestMetamodels;

/**
 * StateMachines: CompositeState is both a State and a StateMachine, so it is contained in
 * "states" and itself contains "states" and "transitions".
 */
class StateMachinesFormatsTest {

    private static EObject load(RepresentationFormat format, String text) {
        EPackage metamodel = TestMetamodels.load("StateMachines");
        FormatValidatorFactory.from(format).create().validate(text, metamodel);
        return ExtractorFactory.from(format).create().extract(text, metamodel);
    }

    /** A class-name tag inside a containment slot, whose object has children of its own. */
    @Test
    void flexmiNestedChildrenOfAnObjectInAContainmentSlot() {
        EObject model = load(RepresentationFormat.FLEXMI, """
            <?nsuri http://statemachines/0.1?>
            <StateMachine _id="sm1" description="M">
              <states>
                <CompositeState _id="cs2" name="Operational">
                  <states _id="s3" name="Idle"/>
                  <states _id="s4" name="Busy"/>
                  <transitions from="s3" to="s4">
                    <event _id="e5" name="start"/>
                  </transitions>
                </CompositeState>
              </states>
            </StateMachine>
            """);
        assertEquals(6, es.uam.llm2model.testutil.TestMetamodels.count(model));
    }

    /** Reference names must not be taken for class names. */
    @Test
    void flexmiOutputOfAnExperimentLoads() {
        EObject model = load(RepresentationFormat.FLEXMI, """
            <?nsuri http://statemachines/0.1?>
            <StateMachine _id="sm1" description="Main hierarchical state machine">
              <states>
                <CompositeState _id="cs2" name="Operational" isInitial="true" isFinal="false">
                  <states _id="s3" name="Idle" isInitial="true" isFinal="false"/>
                  <states _id="s4" name="Processing" isInitial="false" isFinal="false"/>
                  <states _id="s5" name="Paused" isInitial="false" isFinal="false"/>
                  <transitions from="s3" to="s4">
                    <event _id="e6" name="start"/>
                    <action _id="a7" code="beginProcessing()"/>
                    <guard _id="g8" condition="ready"/>
                  </transitions>
                  <transitions from="s4" to="s5">
                    <TimeEvent _id="te9" name="timeout" time="5.0"/>
                    <action _id="a10" code="pauseWork()"/>
                  </transitions>
                  <transitions from="s5" to="s4">
                    <event _id="e11" name="resume"/>
                    <guard _id="g12" condition="resourcesAvailable"/>
                  </transitions>
                </CompositeState>
              </states>
              <states>
                <CompositeState _id="cs13" name="Shutdown" isInitial="false" isFinal="false">
                  <states _id="s14" name="PrepareStop" isInitial="true" isFinal="false"/>
                  <states _id="s15" name="Stopped" isInitial="false" isFinal="true"/>
                  <transitions from="s14" to="s15">
                    <event _id="e16" name="completeStop"/>
                    <action _id="a17" code="finalizeStop()"/>
                  </transitions>
                </CompositeState>
              </states>
              <states _id="s18" name="Error" isInitial="false" isFinal="false"/>
              <states _id="s19" name="Terminated" isInitial="false" isFinal="true"/>
              <transitions from="s18" to="s3">
                <event _id="e20" name="reset"/>
              </transitions>
              <transitions from="s4" to="s18"/>
              <transitions from="s5" to="s18"/>
              <transitions from="cs2" to="cs13"/>
              <transitions from="s15" to="s19"/>
            </StateMachine>
            """);
        assertEquals(29, es.uam.llm2model.testutil.TestMetamodels.count(model));
    }

    /** XMI: a single-valued reference holding two identifiers keeps only one silently in EMF. */
    @Test
    void xmiSingleValuedReferenceWithSeveralIdsIsRejected() {
        String text = """
            <?xml version="1.0" encoding="UTF-8"?>
            <hsm:StateMachine xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI" xmlns:hsm="http://statemachines/0.1" xmi:id="sm1">
              <states xmi:id="s2" name="A"/>
              <states xmi:id="s3" name="B"/>
              <transitions xmi:id="t4" from="s2 s3" to="s3"/>
            </hsm:StateMachine>
            """;
        RuntimeException e = assertThrows(RuntimeException.class, () -> load(RepresentationFormat.XML, text));
        String messages = e.getMessage() + " / " + (e.getCause() == null ? "" : e.getCause().getMessage());
        assertTrue(messages.contains("'from' of class Transition is single-valued"), messages);
    }
}
