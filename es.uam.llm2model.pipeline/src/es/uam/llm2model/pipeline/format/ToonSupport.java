package es.uam.llm2model.pipeline.format;

import java.util.regex.Pattern;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import dev.toonformat.jtoon.JToon;

/** Conversion between TOON (https://toonformat.dev/) and JSON. */
public final class ToonSupport {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** Matches a "key: []" line, optionally as the first field of a list item. */
    private static final Pattern EMPTY_ARRAY_FIELD = Pattern.compile(
            "(?m)^([ \\t]*(?:- )?)([^\\s:\"\\[\\]{}#-][^\\s:\"\\[\\]{}]*|\"(?:[^\"\\\\]|\\\\.)*\"):[ \\t]*\\[\\][ \\t]*$");

    private ToonSupport() {
    }

    /**
     * Encodes a JSON document as TOON.
     */
    public static String fromJson(String json) {
        return JToon.encodeJson(json);
    }

    /**
     * Decodes a TOON document into JSON in strict mode.
     *
     * @throws RuntimeException if the text is not valid TOON
     */
    public static String toJson(String toon) {
        Object decoded;
        try {
            // JToon.decode (not decodeToJson) keeps the original parse error message
            decoded = JToon.decode(normalizeEmptyArrays(toon));
        } catch (RuntimeException e) {
            throw new RuntimeException("Invalid TOON: " + e.getMessage(), e);
        }
        try {
            return MAPPER.writeValueAsString(decoded);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Error converting TOON to JSON", e);
        }
    }

    /** Rewrites "key: []" as the equivalent "key[0]:", which JToon decodes as an empty array. */
    static String normalizeEmptyArrays(String toon) {
        return EMPTY_ARRAY_FIELD.matcher(toon).replaceAll("$1$2[0]:");
    }
}
