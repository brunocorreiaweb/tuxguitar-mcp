package app.tuxguitar.mcp;

import app.tuxguitar.mcp.bridge.TuxGuitarBridge;
import app.tuxguitar.mcp.mcp.McpHttpServer;
import app.tuxguitar.mcp.mcp.ToolRegistry;
import app.tuxguitar.mcp.tools.TuxGuitarTools;
import app.tuxguitar.util.TGContext;
import app.tuxguitar.util.plugin.TGPlugin;
import app.tuxguitar.util.plugin.TGPluginException;

import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * TuxGuitar 2.x plugin entry point discovered via Java SPI
 * ({@code META-INF/services/app.tuxguitar.util.plugin.TGPlugin}).
 *
 * Starts a local MCP Streamable HTTP server on {@code http://127.0.0.1:8765/mcp}
 * (port configurable via {@code -Dtuxguitar.mcp.port=NNNN} or {@code TUXGUITAR_MCP_PORT}).
 */
public final class TGMcpPlugin implements TGPlugin {

    public static final String MODULE_ID = "tuxguitar-mcp";
    public static final String DEFAULT_HOST = "127.0.0.1";
    public static final int DEFAULT_PORT = 8765;

    private static final Logger LOG = Logger.getLogger(TGMcpPlugin.class.getName());

    private McpHttpServer server;

    @Override
    public String getModuleId() {
        return MODULE_ID;
    }

    @Override
    public void connect(TGContext context) throws TGPluginException {
        if (server != null) {
            return;
        }
        int port = resolvePort();
        TuxGuitarBridge bridge = new TuxGuitarBridge(context);
        ToolRegistry registry = new ToolRegistry();
        TuxGuitarTools.registerAll(registry, bridge);

        McpHttpServer httpServer = new McpHttpServer(DEFAULT_HOST, port, registry);
        try {
            httpServer.start();
            this.server = httpServer;
            LOG.info("TuxGuitar MCP server listening at http://" + DEFAULT_HOST + ":" + httpServer.getPort() + "/mcp");
        } catch (IOException e) {
            LOG.log(Level.SEVERE, "Failed to start TuxGuitar MCP server on port " + port, e);
            throw new TGPluginException("Failed to start TuxGuitar MCP server on port " + port, e);
        }
    }

    @Override
    public void disconnect(TGContext context) throws TGPluginException {
        if (server != null) {
            int port = server.getPort();
            server.stop();
            server = null;
            LOG.info("TuxGuitar MCP server stopped (port " + port + ")");
        }
    }

    private static int resolvePort() {
        String prop = System.getProperty("tuxguitar.mcp.port");
        if (prop == null || prop.trim().isEmpty()) {
            prop = System.getenv("TUXGUITAR_MCP_PORT");
        }
        if (prop != null && !prop.trim().isEmpty()) {
            try {
                int parsed = Integer.parseInt(prop.trim());
                if (parsed > 0 && parsed <= 65535) {
                    return parsed;
                }
            } catch (NumberFormatException ignored) {
                LOG.warning("Invalid tuxguitar.mcp.port value '" + prop + "', falling back to " + DEFAULT_PORT);
            }
        }
        return DEFAULT_PORT;
    }
}
