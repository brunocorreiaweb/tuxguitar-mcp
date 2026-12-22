# Contributing to TuxGuitar MCP

Contributions are welcome! Whether you want to add new TuxGuitar notation tools, improve cross-platform packaging, or report bugs, here's how to get started.

## Design Principles

1. **Zero external runtime dependencies**: `tuxguitar-mcp.jar` must remain a single drop-in JAR using only standard Java 11+ libraries and TuxGuitar's provided runtime JARs. (Test-only dependencies like JUnit 5 are fine under `<scope>test</scope>`.)
2. **Always mutate via `TGActionManager`**: Dispatch changes through TuxGuitar's action bus so users always get live UI redraws and native **Cmd+Z / Ctrl+Z** undo support.
3. **Localhost-only by default**: Keep the HTTP server bound to `127.0.0.1` so the plugin never exposes control over the network.
4. **Idempotent tools where possible**: If a TuxGuitar action toggles state (e.g. metronome, open repeat, note effects), check current state before dispatching so callers can pass explicit `true`/`false`.

## Development Setup

```bash
# Run unit tests + build JAR (point to your TuxGuitar 2.x lib/ directory)
mvn clean verify -Dtuxguitar.lib.dir=/path/to/tuxguitar/lib

# Install directly on macOS
./scripts/install-macos.sh
```

## Adding a New Tool

1. Add the tool factory method to the appropriate class in `src/main/java/app/tuxguitar/mcp/tools/` (`InspectionTools`, `CompositionTools`, `TrackTools`, `NoteTools`, or `TransportFileTools`) and register it in its `register(...)` method.
2. Document the tool in `README.md`.
3. Add unit tests for any parsing/helper logic and test live against TuxGuitar 2.x via `curl` or an MCP client.
