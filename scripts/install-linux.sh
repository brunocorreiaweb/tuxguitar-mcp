#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
REPO_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"

TG_DIR="${TUXGUITAR_DIR:-}"
if [ -z "$TG_DIR" ]; then
  for candidate in /opt/tuxguitar /usr/share/tuxguitar "$HOME/tuxguitar"*; do
    if [ -d "$candidate/lib" ]; then
      TG_DIR="$candidate"
      break
    fi
  done
fi

if [ -z "$TG_DIR" ] || [ ! -d "$TG_DIR/lib" ]; then
  echo "Error: Could not locate TuxGuitar 2.x installation. Set TUXGUITAR_DIR=/path/to/tuxguitar" >&2
  exit 1
fi

TG_PLUGINS_DIR="$TG_DIR/share/plugins"
[ -d "$TG_PLUGINS_DIR" ] || TG_PLUGINS_DIR="$TG_DIR/plugins"

echo "Using TuxGuitar: $TG_DIR"
(cd "$REPO_DIR" && mvn -q clean package "-Dtuxguitar.lib.dir=$TG_DIR/lib")
cp "$REPO_DIR/target/tuxguitar-mcp.jar" "$TG_PLUGINS_DIR/tuxguitar-mcp.jar"
echo "Installed -> $TG_PLUGINS_DIR/tuxguitar-mcp.jar"
echo "Restart TuxGuitar and verify with: curl -s http://127.0.0.1:8765/health"
