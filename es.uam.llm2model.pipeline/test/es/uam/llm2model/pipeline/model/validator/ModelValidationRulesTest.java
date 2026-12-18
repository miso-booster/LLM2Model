package es.uam.llm2model.pipeline.model.validator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EcoreFactory;
import org.junit.jupiter.api.Test;

import es.uam.llm2model.pipeline.model.validator.rules.InstanceCountRule;
import es.uam.llm2model.pipeline.model.validator.rules.ReferenceCountRule;
import es.uam.llm2model.testutil.TestMetamodels;

class ModelValidationRulesTest {

    /** MindMap: map → root c1 → subConcepts c2, c3; c2.relatedTo = [c1, c3]; c3.relatedTo = [c1]. */
    @SuppressWarnings("unchecked")
    private static EObject mindMapModel() {
        EPackage mm = TestMetamodels.load("MindMap");
        EClass mapClass = (EClass) mm.getEClassifier("Map"), conceptClass = (EClass) mm.getEClassifier("Concept");
        EReference root = (EReference) mapClass.getEStructuralFeature("root");
        EReference sub = (EReference) conceptClass.getEStructuralFeature("subConcepts");
        EReference related = (EReference) conceptClass.getEStructuralFeature("relatedTo");
        EObject map = mm.getEFactoryInstance().create(mapClass);
        EObject c1 = mm.getEFactoryInstance().create(conceptClass);
        EObject c2 = mm.getEFactoryInstance().create(conceptClass);
        EObject c3 = mm.getEFactoryInstance().create(conceptClass);
        map.eSet(root, c1);
        ((List<EObject>) c1.eGet(sub)).addAll(List.of(c2, c3));
        ((List<EObject>) c2.eGet(related)).addAll(List.of(c1, c3));
        ((List<EObject>) c3.eGet(related)).add(c1);
        return map;
    }

    @Test
    void instanceCountIncludesTheRoot() {
        EObject model = mindMapModel();
        assertTrue(new InstanceCountRule(4).validate(model).isSuccess());
        ModelValidationResult offByOne = new InstanceCountRule(3).validate(model);
        assertFalse(offByOne.isSuccess());
        assertTrue(offByOne.getMessage().startsWith("Expected 3 got 4; count error=1"), offByOne.getMessage());
    }

    @Test
    void referenceCountIgnoresContainmentAndContainerReferences() {
        // 3 cross-references; the parent (container) references are not counted
        EObject model = mindMapModel();
        assertTrue(new ReferenceCountRule(3).validate(model).isSuccess());
        assertFalse(new ReferenceCountRule(5).validate(model).isSuccess());
        // without a number it only reports them
        assertTrue(new ReferenceCountRule().validate(model).isSuccess());
        assertEquals("Got 3 (no number requested)", new ReferenceCountRule().validate(model).getMessage());
    }

    /** PetriNet: Arc.source/target and Node.outgoings/incomings are opposites; each link counts once. */
    @Test
    @SuppressWarnings("unchecked")
    void oppositeReferencesCountOnce() {
        EPackage mm = TestMetamodels.load("307_007_025_PetriNet--1022445456");
        EClass netClass = (EClass) mm.getEClassifier("PetriNet"), arcClass = (EClass) mm.getEClassifier("Arc");
        EObject net = mm.getEFactoryInstance().create(netClass);
        EObject place = mm.getEFactoryInstance().create((EClass) mm.getEClassifier("Place"));
        EObject transition = mm.getEFactoryInstance().create((EClass) mm.getEClassifier("Transition"));
        EObject in = mm.getEFactoryInstance().create(arcClass);
        EObject out = mm.getEFactoryInstance().create(arcClass);
        ((List<EObject>) net.eGet(netClass.getEStructuralFeature("nodes"))).addAll(List.of(place, transition));
        ((List<EObject>) net.eGet(netClass.getEStructuralFeature("arcs"))).addAll(List.of(in, out));
        in.eSet(arcClass.getEStructuralFeature("source"), place);
        in.eSet(arcClass.getEStructuralFeature("target"), transition);
        out.eSet(arcClass.getEStructuralFeature("source"), transition);
        out.eSet(arcClass.getEStructuralFeature("target"), place);
        // EMF also fills Node.outgoings/incomings: 4 links, not 8
        assertEquals(List.of(out), place.eGet(((EClass) mm.getEClassifier("Node")).getEStructuralFeature("incomings")));
        assertTrue(new ReferenceCountRule(4).validate(net).isSuccess());
    }

    /** A reference that is its own opposite (a symmetric relation) holds each link at both objects. */
    @Test
    @SuppressWarnings("unchecked")
    void selfOppositeReferencesCountOncePerPair() {
        EcoreFactory f = EcoreFactory.eINSTANCE;
        EPackage mm = f.createEPackage();
        mm.setName("friends");
        mm.setNsURI("http://friends");
        EClass group = f.createEClass(), person = f.createEClass();
        group.setName("Group");
        person.setName("Person");
        EReference members = f.createEReference();
        members.setName("members");
        members.setEType(person);
        members.setUpperBound(-1);
        members.setContainment(true);
        EReference friends = f.createEReference();
        friends.setName("friends");
        friends.setEType(person);
        friends.setUpperBound(-1);
        friends.setEOpposite(friends);
        group.getEStructuralFeatures().add(members);
        person.getEStructuralFeatures().add(friends);
        mm.getEClassifiers().addAll(List.of(group, person));

        EObject g = mm.getEFactoryInstance().create(group);
        EObject a = mm.getEFactoryInstance().create(person), b = mm.getEFactoryInstance().create(person),
                c = mm.getEFactoryInstance().create(person);
        ((List<EObject>) g.eGet(members)).addAll(List.of(a, b, c));
        ((List<EObject>) a.eGet(friends)).addAll(List.of(b, c));
        assertEquals(List.of(a), b.eGet(friends));
        assertTrue(new ReferenceCountRule(2).validate(g).isSuccess());
    }

    @Test
    void engineRunsEveryRule() {
        ModelValidationEngine engine = new ModelValidationEngine();
        engine.addRules(new InstanceCountRule(4), new ReferenceCountRule(2));
        List<ModelValidationResult> results = engine.validate(mindMapModel());
        assertEquals(List.of("InstanceCount", "ReferenceCount"), results.stream().map(ModelValidationResult::getRuleName).toList());
        assertEquals(List.of(true, false), results.stream().map(ModelValidationResult::isSuccess).toList());
    }

    @Test
    void countMessageReportsDeviations() {
        assertEquals("Expected 20 got 25; count error=5; deviation=25.0%; absolute deviation=25.0%",
            ModelValidationResult.forCount("R", 20, 25).getMessage());
        assertEquals("Expected 20 got 15; count error=-5; deviation=-25.0%; absolute deviation=25.0%",
            ModelValidationResult.forCount("R", 20, 15).getMessage());
        assertTrue(ModelValidationResult.forCount("R", 0, 0).isSuccess());
        assertTrue(ModelValidationResult.forCount("R", 0, 3).getMessage().contains("deviation=N/A"));
    }
}
