#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
REPO_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"

# Auto-detect TuxGuitar 2.x app bundle on macOS unless TUXGUITAR_APP is provided
TG_APP="${TUXGUITAR_APP:-}"
if [ -z "$TG_APP" ]; then
  TG_APP="$(find /Applications -maxdepth 1 -iname "*tuxguitar*.app" | head -n 1 || true)"
fi

if [ -z "$TG_APP" ] || [ ! -d "$TG_APP" ]; then
  echo "Error: Could not find TuxGuitar.app in /Applications. Set TUXGUITAR_APP=/path/to/TuxGuitar.app" >&2
  exit 1
fi

TG_LIB_DIR="$TG_APP/Contents/MacOS/lib"
TG_PLUGINS_DIR="$TG_APP/Contents/MacOS/share/plugins"

echo "Using TuxGuitar: $TG_APP"
echo "Building tuxguitar-mcp.jar..."
(cd "$REPO_DIR" && mvn -q clean package "-Dtuxguitar.lib.dir=$TG_LIB_DIR")

cp "$REPO_DIR/target/tuxguitar-mcp.jar" "$TG_PLUGINS_DIR/tuxguitar-mcp.jar"
echo "Installed -> $TG_PLUGINS_DIR/tuxguitar-mcp.jar"
echo "Restart TuxGuitar and verify with: curl -s http://127.0.0.1:8765/health"
