package app.tuxguitar.mcp.mcp;

import app.tuxguitar.mcp.json.Json;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class McpHttpServerTest {

    private McpHttpServer server;
    private HttpClient client;
    private String baseUrl;

    @BeforeEach
    void setUp() throws Exception {
        ToolRegistry registry = new ToolRegistry();
        registry.register(new McpTool() {
            @Override public String name() { return "echo"; }
            @Override public String description() { return "Echoes message"; }
            @Override public Map<String, Object> inputSchema() {
                return Json.object("type", "object", "properties", Json.object("msg", Json.object("type", "string")));
            }
            @Override public Object execute(Map<String, Object> args) {
                return Json.object("echoed", args.get("msg"));
            }
        });
        registry.register(new McpTool() {
            @Override public String name() { return "boom"; }
            @Override public String description() { return "Always fails"; }
            @Override public Map<String, Object> inputSchema() {
                return Json.object("type", "object", "properties", Json.object());
            }
            @Override public Object execute(Map<String, Object> args) {
                throw new IllegalArgumentException("bad input");
            }
        });

        server = new McpHttpServer("127.0.0.1", 0, registry);
        server.start();
        client = HttpClient.newHttpClient();
        baseUrl = "http://127.0.0.1:" + server.getPort();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop();
        }
    }

    @Test
    void healthEndpointReportsServerInfo() throws Exception {
        HttpResponse<String> res = client.send(
                HttpRequest.newBuilder(URI.create(baseUrl + "/health")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, res.statusCode());
        Map<String, Object> body = Json.parseObject(res.body());
        assertEquals("ok", body.get("status"));
        assertEquals("tuxguitar-mcp", body.get("server"));
        assertEquals(2L, body.get("tools"));
    }

    @Test
    void initializeListCallAndErrorsFollowMcpSpec() throws Exception {
        // initialize
        HttpResponse<String> init = postMcp("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-03-26\"}}");
        assertEquals(200, init.statusCode());
        assertTrue(init.headers().firstValue("Mcp-Session-Id").isPresent());
        Map<String, Object> initBody = Json.parseObject(init.body());
        assertEquals(1L, initBody.get("id"));
        assertNotNull(initBody.get("result"));

        // notification -> 202 Accepted
        HttpResponse<String> notif = postMcp("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}");
        assertEquals(202, notif.statusCode());

        // tools/list
        HttpResponse<String> list = postMcp("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\",\"params\":{}}");
        assertEquals(200, list.statusCode());
        Map<?, ?> listResult = (Map<?, ?>) Json.parseObject(list.body()).get("result");
        assertEquals(2, ((List<?>) listResult.get("tools")).size());

        // tools/call success
        HttpResponse<String> call = postMcp("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{\"name\":\"echo\",\"arguments\":{\"msg\":\"rock\"}}}");
        assertEquals(200, call.statusCode());
        Map<?, ?> callResult = (Map<?, ?>) Json.parseObject(call.body()).get("result");
        assertEquals(Boolean.FALSE, callResult.get("isError"));

        // tools/call error -> isError=true
        HttpResponse<String> errCall = postMcp("{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tools/call\",\"params\":{\"name\":\"boom\",\"arguments\":{}}}");
        assertEquals(200, errCall.statusCode());
        Map<?, ?> errResult = (Map<?, ?>) Json.parseObject(errCall.body()).get("result");
        assertEquals(Boolean.TRUE, errResult.get("isError"));

        // unknown method -> JSON-RPC -32601
        HttpResponse<String> unknown = postMcp("{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"does/not/exist\"}");
        assertEquals(200, unknown.statusCode());
        Map<?, ?> rpcErr = (Map<?, ?>) Json.parseObject(unknown.body()).get("error");
        assertEquals(-32601L, rpcErr.get("code"));

        // malformed JSON -> 400 + -32700
        HttpResponse<String> bad = postMcp("{not json");
        assertEquals(400, bad.statusCode());
        Map<?, ?> parseErr = (Map<?, ?>) Json.parseObject(bad.body()).get("error");
        assertEquals(-32700L, parseErr.get("code"));

        // DELETE /mcp -> 204
        HttpResponse<String> del = client.send(
                HttpRequest.newBuilder(URI.create(baseUrl + "/mcp")).DELETE().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(204, del.statusCode());
    }

    private HttpResponse<String> postMcp(String body) throws Exception {
        return client.send(
                HttpRequest.newBuilder(URI.create(baseUrl + "/mcp"))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
