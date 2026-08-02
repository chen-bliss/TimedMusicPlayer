#!/usr/bin/env bash
# Build TimedMusicPlayer runnable JAR (main jar + Class-Path libs + icons)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
OUT="$ROOT/out"
DIST="$ROOT/dist"
JAR_NAME="TimedMusicPlayer.jar"
VERSION="${VERSION:-2.3.0}"

rm -rf "$OUT" "$DIST"
mkdir -p "$OUT" "$DIST/lib" "$DIST/icons"

echo "==> Compiling sources (Java $(javac -version 2>&1 | awk '{print $2}'))..."
javac --release 11 -encoding UTF-8 -cp "$ROOT/lib/*" -d "$OUT" "$ROOT"/src/*.java

echo "==> Copying icon resources..."
mkdir -p "$OUT/icons"
cp -f "$ROOT"/src/resources/icons/*.png "$OUT/icons/"
cp -f "$ROOT"/src/resources/icons/app-128.png "$DIST/icons/" 2>/dev/null || true
cp -f "$ROOT"/src/resources/icons/app-256.png "$DIST/icons/" 2>/dev/null || true

echo "==> Packaging $JAR_NAME..."
cp "$ROOT/src/META-INF/MANIFEST.MF" "$OUT/MANIFEST.MF"
printf '\n' >> "$OUT/MANIFEST.MF"
jar cfm "$DIST/$JAR_NAME" "$OUT/MANIFEST.MF" -C "$OUT" .

cp "$ROOT"/lib/*.jar "$DIST/lib/"
cp "$ROOT/README.md" "$DIST/" 2>/dev/null || true
cp "$ROOT/README_EN.md" "$DIST/" 2>/dev/null || true
cp "$ROOT/LICENSE" "$DIST/" 2>/dev/null || true

cat > "$DIST/run.sh" <<'EOF'
#!/usr/bin/env bash
DIR="$(cd "$(dirname "$0")" && pwd)"
exec java -jar "$DIR/TimedMusicPlayer.jar" "$@"
EOF
cat > "$DIST/run.bat" <<'EOF'
@echo off
cd /d "%~dp0"
start "" javaw -jar TimedMusicPlayer.jar %*
EOF
# macOS helper: open without terminal when double-clicked via Automator users can wrap this
cat > "$DIST/run-mac.command" <<'EOF'
#!/bin/bash
cd "$(dirname "$0")"
exec java -jar TimedMusicPlayer.jar "$@"
EOF
chmod +x "$DIST/run.sh" "$DIST/run-mac.command"

echo "==> Build complete: $DIST/$JAR_NAME (v$VERSION)"
echo "    Run: java -jar $DIST/$JAR_NAME"
echo "    Or:  $DIST/run.sh"
