package es.uam.llm2model.pipeline.format;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

class ToonSupportTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static JsonNode decode(String toon) throws Exception {
        return JSON.readTree(ToonSupport.toJson(toon));
    }

    @Test
    void emptyArrayInsideListItemIsAnArray() throws Exception {
        // JToon decodes "key: []" inside a list item as the string "[]"
        JsonNode json = decode("""
            items[1]:
              - id: a
                children: []
            """);
        JsonNode children = json.get("items").get(0).get("children");
        assertEquals(true, children.isArray());
        assertEquals(0, children.size());
    }

    @Test
    void emptyArrayOnTheHyphenLineIsAnArray() throws Exception {
        JsonNode json = decode("""
            items[1]:
              - children: []
                id: a
            """);
        assertEquals(true, json.get("items").get(0).get("children").isArray());
    }

    @Test
    void quotedEmptyArrayStaysAString() throws Exception {
        assertEquals("[]", decode("value: \"[]\"").get("value").asText());
        assertEquals("value: \"[]\"", ToonSupport.normalizeEmptyArrays("value: \"[]\""));
    }

    @Test
    void normalizesOnlyEmptyArrayFields() {
        assertEquals("  - key[0]:\n  other[0]:\n  text: a []",
            ToonSupport.normalizeEmptyArrays("  - key: []\n  other: []\n  text: a []"));
    }

    @Test
    void decodesTabularArraysWithNestedFieldGroups() throws Exception {
        JsonNode json = decode("""
            books[2]{id,attributes{title}}:
              b1,Clean Code
              b2,"9780201633610"
            """);
        assertEquals("Clean Code", json.get("books").get(0).get("attributes").get("title").asText());
        assertEquals("9780201633610", json.get("books").get(1).get("attributes").get("title").asText());
    }

    @Test
    void roundTripsJson() throws Exception {
        String json = "{\"a\":[1,2],\"b\":{\"c\":\"x, y\",\"d\":[]},\"e\":[{\"f\":true},{\"f\":false}]}";
        assertEquals(JSON.readTree(json), decode(ToonSupport.fromJson(json)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "items[2]:\n  - a: 1\n",                     // fewer items than declared
        "items[1]: a,b\n",                           // more values than declared
        "rows[1]{a,b}:\n  1\n",                      // missing tabular field
        "a: 1\na: 2\n",                              // duplicate key
        "a:\n    b: 1\n",                            // indentation jump
        "a:\n   b: 1\n",                             // indentation not a multiple of 2
        "items[2]:\n  - a: 1\n    - a: 2\n" })       // sibling indented too deep
    void strictModeRejects(String toon) {
        assertThrows(RuntimeException.class, () -> ToonSupport.toJson(toon));
    }
}
