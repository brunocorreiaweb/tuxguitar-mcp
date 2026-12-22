package app.tuxguitar.mcp.tools;

import app.tuxguitar.mcp.bridge.TuxGuitarBridge;
import app.tuxguitar.mcp.json.Json;
import app.tuxguitar.mcp.mcp.McpTool;
import app.tuxguitar.mcp.mcp.ToolRegistry;
import app.tuxguitar.song.models.TGBeat;
import app.tuxguitar.song.models.TGMeasure;
import app.tuxguitar.song.models.TGNote;
import app.tuxguitar.song.models.TGVoice;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Registers all built-in TuxGuitar MCP tools and provides shared schema/argument helpers.
 */
public final class TuxGuitarTools {

    private TuxGuitarTools() {}

    public static void registerAll(ToolRegistry registry, TuxGuitarBridge bridge) {
        InspectionTools.register(registry, bridge);
        CompositionTools.register(registry, bridge);
        TrackTools.register(registry, bridge);
        NoteTools.register(registry, bridge);
        TransportFileTools.register(registry, bridge);
    }

    @FunctionalInterface
    interface ToolExecutor {
        Object run(Map<String, Object> args) throws Exception;
    }

    static McpTool tool(String name, String description, Map<String, Object> inputSchema, ToolExecutor fn) {
        return new McpTool() {
            @Override public String name() { return name; }
            @Override public String description() { return description; }
            @Override public Map<String, Object> inputSchema() { return inputSchema; }
            @Override public Object execute(Map<String, Object> arguments) throws Exception { return fn.run(arguments); }
        };
    }

    static Map<String, Object> emptySchema() {
        return Json.object(
                "type", "object",
                "properties", new LinkedHashMap<String, Object>()
        );
    }

    static Map<String, Object> schema(Map<String, Object> properties, List<Object> required) {
        Map<String, Object> s = Json.object(
                "type", "object",
                "properties", properties
        );
        if (required != null && !required.isEmpty()) {
            s.put("required", required);
        }
        return s;
    }

    static Map<String, Object> prop(String type, String description) {
        return Json.object("type", type, "description", description);
    }

    static Map<String, Object> propEnum(String type, String description, List<Object> values) {
        return Json.object("type", type, "description", description, "enum", values);
    }

    static int reqInt(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v instanceof Number) {
            return ((Number) v).intValue();
        }
        throw new IllegalArgumentException("Missing or invalid integer parameter: " + key);
    }

    static int optInt(Map<String, Object> args, String key, int def) {
        Object v = args.get(key);
        return (v instanceof Number) ? ((Number) v).intValue() : def;
    }

    static double reqDouble(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v instanceof Number) {
            return ((Number) v).doubleValue();
        }
        throw new IllegalArgumentException("Missing or invalid numeric parameter: " + key);
    }

    static String reqString(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v instanceof String && !((String) v).isEmpty()) {
            return (String) v;
        }
        throw new IllegalArgumentException("Missing or invalid string parameter: " + key);
    }

    static boolean optBool(Map<String, Object> args, String key, boolean def) {
        Object v = args.get(key);
        return (v instanceof Boolean) ? (Boolean) v : def;
    }

    static String optString(Map<String, Object> args, String key, String def) {
        Object v = args.get(key);
        return (v instanceof String) ? (String) v : def;
    }

    static String nonNull(String s) {
        return s != null ? s : "";
    }

    static int clamp(int val, int min, int max) {
        return Math.max(min, Math.min(max, val));
    }

    static TGBeat findBeat(TGMeasure measure, long targetTick) {
        for (int b = 0; b < measure.countBeats(); b++) {
            TGBeat beat = measure.getBeat(b);
            if (Math.abs(beat.getStart() - targetTick) <= 2) {
                return beat;
            }
        }
        return null;
    }

    static TGNote findNote(TGMeasure measure, long targetTick, int stringNum, int voiceIndex) {
        TGBeat beat = findBeat(measure, targetTick);
        if (beat == null) {
            return null;
        }
        TGVoice voice = beat.getVoice(voiceIndex);
        if (voice == null) {
            return null;
        }
        for (int n = 0; n < voice.countNotes(); n++) {
            TGNote note = voice.getNote(n);
            if (note.getString() == stringNum) {
                return note;
            }
        }
        return null;
    }
}
