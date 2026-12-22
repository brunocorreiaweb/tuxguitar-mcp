package app.tuxguitar.mcp.json;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class JsonTest {

    @Test
    void parsesIntegersAsLongAndFloatsAsDouble() {
        Map<String, Object> obj = Json.parseObject("{\"id\":1,\"neg\":-42,\"beat\":1.5,\"sci\":1e2}");
        assertEquals(Long.class, obj.get("id").getClass());
        assertEquals(1L, obj.get("id"));
        assertEquals(-42L, obj.get("neg"));
        assertEquals(Double.class, obj.get("beat").getClass());
        assertEquals(1.5, obj.get("beat"));
        assertEquals(100.0, obj.get("sci"));
        assertEquals("{\"id\":1,\"neg\":-42,\"beat\":1.5,\"sci\":100.0}", Json.stringify(obj));
    }

    @Test
    void roundTripsNestedStructuresAndEscapes() {
        Map<String, Object> input = Json.object(
                "title", "Line 1\n\"Quoted\" \\ tab\t\u266A",
                "active", true,
                "empty", null,
                "items", Json.array(1, 2.25, false, Json.object("k", "v"))
        );
        String serialized = Json.stringify(input);
        Map<String, Object> parsed = Json.parseObject(serialized);

        assertEquals("Line 1\n\"Quoted\" \\ tab\t\u266A", parsed.get("title"));
        assertEquals(Boolean.TRUE, parsed.get("active"));
        assertNull(parsed.get("empty"));
        List<?> items = (List<?>) parsed.get("items");
        assertEquals(4, items.size());
        assertEquals(1L, items.get(0));
        assertEquals(2.25, items.get(1));
        assertEquals(Boolean.FALSE, items.get(2));
        assertEquals("v", ((Map<?, ?>) items.get(3)).get("k"));
    }

    @Test
    void rejectsMalformedJson() {
        assertThrows(IllegalArgumentException.class, () -> Json.parse(""));
        assertThrows(IllegalArgumentException.class, () -> Json.parse("{unquoted: 1}"));
        assertThrows(IllegalArgumentException.class, () -> Json.parse("[1, 2"));
        assertThrows(IllegalArgumentException.class, () -> Json.parse("{\"a\":1} trailing"));
    }
}
