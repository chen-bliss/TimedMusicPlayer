#!/usr/bin/env bash
# Build TimedMusicPlayer fat-friendly runnable JAR (main jar + Class-Path libs)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
OUT="$ROOT/out"
DIST="$ROOT/dist"
JAR_NAME="TimedMusicPlayer.jar"
VERSION="${VERSION:-2.0.0}"

rm -rf "$OUT" "$DIST"
mkdir -p "$OUT" "$DIST/lib"

echo "==> Compiling sources (Java $(javac -version 2>&1 | awk '{print $2}'))..."
# Target Java 11 for broader runtime support without obsolete --release 8 warnings on JDK 21+
javac --release 11 -encoding UTF-8 -cp "$ROOT/lib/*" -d "$OUT" "$ROOT"/src/*.java

echo "==> Packaging $JAR_NAME..."
# Ensure MANIFEST ends with a newline (jar requirement)
cp "$ROOT/src/META-INF/MANIFEST.MF" "$OUT/MANIFEST.MF"
printf '\n' >> "$OUT/MANIFEST.MF"
jar cfm "$DIST/$JAR_NAME" "$OUT/MANIFEST.MF" -C "$OUT" .

cp "$ROOT"/lib/*.jar "$DIST/lib/"
cp "$ROOT/README.md" "$DIST/" 2>/dev/null || true
cp "$ROOT/README_EN.md" "$DIST/" 2>/dev/null || true
cp "$ROOT/LICENSE" "$DIST/" 2>/dev/null || true

# Convenience launcher scripts
cat > "$DIST/run.sh" <<'EOF'
#!/usr/bin/env bash
DIR="$(cd "$(dirname "$0")" && pwd)"
exec java -jar "$DIR/TimedMusicPlayer.jar" "$@"
EOF
cat > "$DIST/run.bat" <<'EOF'
@echo off
cd /d "%~dp0"
java -jar TimedMusicPlayer.jar %*
EOF
chmod +x "$DIST/run.sh"

echo "==> Build complete: $DIST/$JAR_NAME (v$VERSION)"
echo "    Run: java -jar $DIST/$JAR_NAME"
echo "    Or:  $DIST/run.sh"
