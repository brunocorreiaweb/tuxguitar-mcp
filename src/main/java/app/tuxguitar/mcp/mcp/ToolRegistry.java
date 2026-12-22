package app.tuxguitar.mcp.mcp;

import app.tuxguitar.mcp.json.Json;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Holds all registered MCP tools and builds the MCP tools/list response.
 */
public final class ToolRegistry {

    private final Map<String, McpTool> tools = new LinkedHashMap<>();

    public void register(McpTool tool) {
        tools.put(tool.name(), tool);
    }

    public McpTool get(String name) {
        return tools.get(name);
    }

    public List<Map<String, Object>> listDescriptors() {
        List<Map<String, Object>> out = new ArrayList<>(tools.size());
        for (McpTool tool : tools.values()) {
            out.add(Json.object(
                    "name", tool.name(),
                    "description", tool.description(),
                    "inputSchema", tool.inputSchema()
            ));
        }
        return out;
    }

    public Map<String, McpTool> all() {
        return Collections.unmodifiableMap(tools);
    }
}
