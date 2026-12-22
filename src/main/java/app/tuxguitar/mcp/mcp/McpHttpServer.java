package app.tuxguitar.mcp.mcp;

import app.tuxguitar.mcp.json.Json;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lightweight MCP Streamable HTTP server built on JDK's {@link HttpServer}.
 * Binds strictly to localhost (127.0.0.1) by default.
 *
 * Endpoints:
 *   GET  /health  - Health & version probe
 *   POST /mcp     - MCP JSON-RPC 2.0 endpoint (initialize, ping, tools/list, tools/call)
 *   DELETE /mcp   - MCP session close
 */
public final class McpHttpServer {

    public static final String PROTOCOL_VERSION = "2025-03-26";
    public static final String SERVER_NAME = "tuxguitar-mcp";
    public static final String SERVER_VERSION = "0.1.0";

    private final String host;
    private final int port;
    private final ToolRegistry registry;

    private HttpServer server;
    private ExecutorService executor;

    public McpHttpServer(String host, int port, ToolRegistry registry) {
        this.host = host;
        this.port = port;
        this.registry = registry;
    }

    public synchronized void start() throws IOException {
        if (server != null) {
            return;
        }
        HttpServer http = HttpServer.create(new InetSocketAddress(host, port), 0);
        executor = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "tuxguitar-mcp-http");
            t.setDaemon(true);
            return t;
        });
        http.setExecutor(executor);
        http.createContext("/health", this::handleHealth);
        http.createContext("/mcp", this::handleMcp);
        http.start();
        server = http;
    }

    public synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    public int getPort() {
        return server != null ? server.getAddress().getPort() : port;
    }

    private void handleHealth(HttpExchange exchange) throws IOException {
        addCorsHeaders(exchange.getResponseHeaders());
        if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return;
        }
        Map<String, Object> body = Json.object(
                "status", "ok",
                "server", SERVER_NAME,
                "version", SERVER_VERSION,
                "protocolVersion", PROTOCOL_VERSION,
                "tools", registry.all().size()
        );
        sendJson(exchange, 200, body);
    }

    private void handleMcp(HttpExchange exchange) throws IOException {
        addCorsHeaders(exchange.getResponseHeaders());
        String method = exchange.getRequestMethod();
        if ("OPTIONS".equalsIgnoreCase(method)) {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return;
        }
        if ("DELETE".equalsIgnoreCase(method)) {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return;
        }
        if ("GET".equalsIgnoreCase(method)) {
            // Streamable HTTP allows returning 405 when unsolicited server-initiated SSE streams are not used.
            sendJson(exchange, 405, Json.object("error", "Use POST /mcp for JSON-RPC requests"));
            return;
        }
        if (!"POST".equalsIgnoreCase(method)) {
            sendJson(exchange, 405, Json.object("error", "Method not allowed: " + method));
            return;
        }

        String rawBody = readBody(exchange.getRequestBody());
        if (rawBody.trim().isEmpty()) {
            sendJson(exchange, 400, jsonRpcError(null, -32700, "Empty request body"));
            return;
        }

        Map<String, Object> request;
        try {
            request = Json.parseObject(rawBody);
        } catch (Exception e) {
            sendJson(exchange, 400, jsonRpcError(null, -32700, "Parse error: " + e.getMessage()));
            return;
        }

        Object id = request.get("id");
        boolean hasId = request.containsKey("id");
        String rpcMethod = request.get("method") instanceof String ? (String) request.get("method") : null;
        @SuppressWarnings("unchecked")
        Map<String, Object> params = request.get("params") instanceof Map
                ? (Map<String, Object>) request.get("params")
                : Collections.emptyMap();

        if (rpcMethod == null) {
            sendJson(exchange, 400, jsonRpcError(id, -32600, "Invalid Request: missing method"));
            return;
        }

        // JSON-RPC notifications (no id) get 202 Accepted with empty body per MCP Streamable HTTP spec.
        if (!hasId || rpcMethod.startsWith("notifications/")) {
            exchange.sendResponseHeaders(202, -1);
            exchange.close();
            return;
        }

        try {
            switch (rpcMethod) {
                case "initialize":
                    String requestedVersion = params.get("protocolVersion") instanceof String
                            ? (String) params.get("protocolVersion")
                            : PROTOCOL_VERSION;
                    String negotiated = requestedVersion.isEmpty() ? PROTOCOL_VERSION : requestedVersion;
                    String sessionId = UUID.randomUUID().toString();
                    exchange.getResponseHeaders().set("Mcp-Session-Id", sessionId);
                    Map<String, Object> initResult = Json.object(
                            "protocolVersion", negotiated,
                            "capabilities", Json.object(
                                    "tools", Json.object("listChanged", false)
                            ),
                            "serverInfo", Json.object(
                                    "name", SERVER_NAME,
                                    "version", SERVER_VERSION
                            ),
                            "instructions", "Connected to a live TuxGuitar 2.x instance. Use get_song_info and list_tracks to inspect the open tab before editing. Edits are applied through TuxGuitar's action system with native undo support."
                    );
                    sendJson(exchange, 200, jsonRpcResult(id, initResult));
                    return;

                case "ping":
                    sendJson(exchange, 200, jsonRpcResult(id, Collections.emptyMap()));
                    return;

                case "tools/list":
                    sendJson(exchange, 200, jsonRpcResult(id, Json.object(
                            "tools", registry.listDescriptors()
                    )));
                    return;

                case "tools/call":
                    handleToolCall(exchange, id, params);
                    return;

                case "resources/list":
                    sendJson(exchange, 200, jsonRpcResult(id, Json.object(
                            "resources", Collections.emptyList()
                    )));
                    return;

                case "prompts/list":
                    sendJson(exchange, 200, jsonRpcResult(id, Json.object(
                            "prompts", Collections.emptyList()
                    )));
                    return;

                default:
                    sendJson(exchange, 200, jsonRpcError(id, -32601, "Method not found: " + rpcMethod));
            }
        } catch (Exception e) {
            sendJson(exchange, 200, jsonRpcError(id, -32603, "Internal error: " + e.getMessage()));
        }
    }

    @SuppressWarnings("unchecked")
    private void handleToolCall(HttpExchange exchange, Object id, Map<String, Object> params) throws IOException {
        String toolName = params.get("name") instanceof String ? (String) params.get("name") : null;
        if (toolName == null || toolName.isEmpty()) {
            sendJson(exchange, 200, jsonRpcError(id, -32602, "Missing tool name"));
            return;
        }
        McpTool tool = registry.get(toolName);
        if (tool == null) {
            sendJson(exchange, 200, jsonRpcError(id, -32602, "Unknown tool: " + toolName));
            return;
        }
        Map<String, Object> args = params.get("arguments") instanceof Map
                ? (Map<String, Object>) params.get("arguments")
                : Collections.emptyMap();

        try {
            Object result = tool.execute(args);
            String text = (result instanceof String) ? (String) result : Json.stringify(result);
            Map<String, Object> toolResult = Json.object(
                    "content", Json.array(Json.object("type", "text", "text", text)),
                    "isError", false
            );
            sendJson(exchange, 200, jsonRpcResult(id, toolResult));
        } catch (Exception e) {
            String message = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            Map<String, Object> errorResult = Json.object(
                    "content", Json.array(Json.object("type", "text", "text", "Error: " + message)),
                    "isError", true
            );
            sendJson(exchange, 200, jsonRpcResult(id, errorResult));
        }
    }

    private static Map<String, Object> jsonRpcResult(Object id, Object result) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("jsonrpc", "2.0");
        map.put("id", id);
        map.put("result", result);
        return map;
    }

    private static Map<String, Object> jsonRpcError(Object id, int code, String message) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("jsonrpc", "2.0");
        map.put("id", id);
        map.put("error", Json.object("code", code, "message", message));
        return map;
    }

    private static void addCorsHeaders(Headers headers) {
        headers.set("Access-Control-Allow-Origin", "*");
        headers.set("Access-Control-Allow-Methods", "GET, POST, DELETE, OPTIONS");
        headers.set("Access-Control-Allow-Headers", "Content-Type, Accept, Mcp-Session-Id, MCP-Protocol-Version");
        headers.set("Access-Control-Expose-Headers", "Mcp-Session-Id");
    }

    private static void sendJson(HttpExchange exchange, int status, Object payload) throws IOException {
        byte[] bytes = Json.stringify(payload).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static String readBody(InputStream in) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) {
            baos.write(buf, 0, n);
        }
        return new String(baos.toByteArray(), StandardCharsets.UTF_8);
    }
}
