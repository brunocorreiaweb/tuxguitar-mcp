# TuxGuitar MCP Plugin

An open-source, zero-dependency **Model Context Protocol (MCP)** plugin for **TuxGuitar 2.x** that lets AI assistants inspect, compose, edit, play, and export tabs live inside your running TuxGuitar app — with native **Undo/Redo** support.

## Highlights

- **Single `.jar` drop-in**: Zero external runtime dependencies (~55 KB JAR). Uses JDK's built-in `HttpServer` and TuxGuitar 2.x's native Java SPI (`TGPlugin`).
- **MCP Streamable HTTP**: Serves `http://127.0.0.1:8765/mcp` (plus `GET /health`), strictly bound to `127.0.0.1`.
- **Native UI redraws & Undo/Redo**: Every edit runs through TuxGuitar's `TGActionManager`, so changes appear immediately in the tab editor and **Cmd+Z / Ctrl+Z** works as expected.
- **Full multi-track & drum support**: Works with guitars, basses, keys, custom tunings, GM instruments, note techniques, and General MIDI drum kits.

## Included MCP Tools (38 tools)

| Category | Tools |
|---|---|
| **Inspection** | `get_song_info`, `list_tracks`, `get_measure`, `list_percussion_keys`, `list_instruments`, `list_file_formats` |
| **Song & Composition** | `new_song`, `set_song_info`, `set_tempo`, `set_time_signature`, `set_key_signature`, `set_triplet_feel`, `add_measures`, `remove_measure`, `clean_measure`, `copy_measure`, `set_repeat`, `set_marker`, `remove_marker` |
| **Tracks** | `add_track`, `update_track`, `remove_track`, `set_track_tuning`, `set_track_instrument` |
| **Notes & Articulation** | `set_note`, `write_measure_notes`, `delete_note`, `set_note_effect`, `set_chord`, `set_beat_text`, `undo`, `redo` |
| **Transport & Files** | `play`, `stop`, `set_metronome`, `set_loop`, `open_file`, `save_file` |

## Requirements

- **TuxGuitar 2.0+** (tested on TuxGuitar 2.0.1)
- To build from source: **JDK 11+** and **Apache Maven 3.8+**

## Installation

### Option 1: Drop in a prebuilt JAR
Download `tuxguitar-mcp.jar` from GitHub Releases and copy it into TuxGuitar's `share/plugins/` directory:

- **macOS**: `/Applications/tuxguitar-2.x.x-*.app/Contents/MacOS/share/plugins/`
- **Linux**: `/opt/tuxguitar/share/plugins/` or `/usr/share/tuxguitar/plugins/`
- **Windows**: `C:\Program Files\tuxguitar\share\plugins\`

### Option 2: Build & install from source

**macOS:**
```bash
chmod +x scripts/install-macos.sh
./scripts/install-macos.sh
```

**Linux:**
```bash
chmod +x scripts/install-linux.sh
./scripts/install-linux.sh
```

**Any OS (manual Maven build):**
```bash
mvn clean verify -Dtuxguitar.lib.dir=/path/to/tuxguitar/lib
cp target/tuxguitar-mcp.jar /path/to/tuxguitar/share/plugins/
```

Restart TuxGuitar and verify:
```bash
curl -s http://127.0.0.1:8765/health
```

### Configuration
- **Port**: Defaults to `8765`. Override with `TUXGUITAR_MCP_PORT=9000` or `-Dtuxguitar.mcp.port=9000`.
- **Enable / Disable**: Toggle anytime in TuxGuitar via **Tools → Plugins → MCP Server (AI Bridge)**.

## Connecting an AI Client

### Antigravity (`~/.gemini/config/mcp_config.json`)
```json
{
  "mcpServers": {
    "tuxguitar": {
      "url": "http://127.0.0.1:8765/mcp"
    }
  }
}
```

### Claude Code / Cursor / VS Code (Streamable HTTP)
Point your client's MCP server config to `http://127.0.0.1:8765/mcp` (key name `url` or `serverUrl` depending on client).

### Stdio-only clients (via `mcp-remote`)
```json
{
  "mcpServers": {
    "tuxguitar": {
      "command": "npx",
      "args": ["-y", "mcp-remote", "http://127.0.0.1:8765/mcp"]
    }
  }
}
```

## License

MIT — see [LICENSE](LICENSE).
