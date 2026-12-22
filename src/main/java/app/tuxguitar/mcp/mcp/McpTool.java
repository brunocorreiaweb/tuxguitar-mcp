package app.tuxguitar.mcp.mcp;

import java.util.Map;

/**
 * Represents a single MCP tool exposed over tools/list and callable via tools/call.
 */
public interface McpTool {

    String name();

    String description();

    Map<String, Object> inputSchema();

    /**
     * Executes the tool and returns a JSON-serializable result object (Map, List, String, etc.).
     */
    Object execute(Map<String, Object> arguments) throws Exception;
}
