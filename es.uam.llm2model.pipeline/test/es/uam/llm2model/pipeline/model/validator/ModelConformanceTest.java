package es.uam.llm2model.pipeline.model.validator;

import static org.junit.jupiter.api.Assertions.assertFalse;

import org.eclipse.emf.ecore.EObject;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import es.uam.llm2model.testutil.GenericModel;
import es.uam.llm2model.testutil.TestMetamodels;

class ModelConformanceTest {

    /** The EMF validation must run on any model, also on metamodels whose classes extend Ecore's. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("es.uam.llm2model.testutil.TestMetamodels#namesWithoutUml")
    void validationRunsOnEveryMetamodel(String metamodelName) {
        EObject model = GenericModel.build(TestMetamodels.load(metamodelName));
        try {
            ModelConformance.checkModel(model);
        } catch (RuntimeException e) {
            assertFalse(e.getMessage().contains("Validation failed with an exception"), e.getMessage());
        }
    }
}
