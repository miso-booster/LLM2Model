package es.uam.llm2model.pipeline;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;


import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.junit.jupiter.api.Test;

import es.uam.llm2model.pipeline.extractor.ExtractorFactory;
import es.uam.llm2model.pipeline.format.RdfSupport;
import es.uam.llm2model.pipeline.format.RepresentationFormat;
import es.uam.llm2model.pipeline.format.validator.FormatValidatorFactory;
import es.uam.llm2model.testutil.TestMetamodels;

/** A model that places an object in two containers is rejected. */
class DoubleContainmentTest {

    private static final EPackage METAMODEL = TestMetamodels.load("cpntools");

    private static EObject load(RepresentationFormat format, String text) {
        FormatValidatorFactory.from(format).create().validate(text, METAMODEL);
        return ExtractorFactory.from(format).create().extract(text, METAMODEL);
    }

    private static void assertRejected(RepresentationFormat format, String text, String expected) {
        Exception e = assertThrows(Exception.class, () -> load(format, text));
        StringBuilder messages = new StringBuilder();
        for (Throwable t = e; t != null; t = t.getCause()) messages.append(t.getMessage()).append('\n');
        assertTrue(messages.toString().contains(expected), messages.toString());
    }

    @Test
    void rdfRejectsAnObjectInTwoContainers() {
        assertRejected(RepresentationFormat.RDF, "@prefix mm: <" + RdfSupport.namespace(METAMODEL) + "> .\n" + """
            @prefix : <http://example.org/model#> .
            :n1 a mm:Cpnet ; mm:binder :b2 .
            :b2 a mm:Binder ; mm:pages :p3 .
            :p3 a mm:Page ; mm:group :g4 ; mm:places :l5 .
            :g4 a mm:Group ; mm:groupElms :x6 .
            :l5 a mm:Place ; mm:port :x6 .
            :x6 a mm:Port .
            """, "contained more than once");
    }

    @Test
    void xmiRejectsAContainmentWrittenAsAnIdentifier() {
        assertRejected(RepresentationFormat.XML, """
            <?xml version="1.0" encoding="UTF-8"?>
            <cpntools:Cpnet xmi:version="2.0" xmlns:xmi="http://www.omg.org/XMI" xmlns:cpntools="http://io.github.abelgomez/cpntools/1.0" xmi:id="n1">
              <binder xmi:id="b2"><pages xmi:id="p3">
                <group xmi:id="g4" groupElms="x6"/>
                <places xmi:id="l5"><port xmi:id="x6"/></places>
              </pages></binder>
            </cpntools:Cpnet>
            """, "must hold nested elements");
    }

    @Test
    void flexmiRejectsAContainmentNamingAnObjectNestedElsewhere() {
        assertRejected(RepresentationFormat.FLEXMI, """
            <?nsuri http://io.github.abelgomez/cpntools/1.0?>
            <Cpnet _id="n1">
              <Binder _id="b2">
                <Page _id="p3">
                  <Group _id="g4" groupElms="x6"/>
                  <Place _id="l5"><Port _id="x6"/></Place>
                </Page>
              </Binder>
            </Cpnet>
            """, "Unknown attribute 'groupElms'");
    }

}
