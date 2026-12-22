#!/bin/bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TOOLS_DIR="${TOOLS_DIR:?Set TOOLS_DIR to the exact-stock input directory}"
STOCK="$TOOLS_DIR/out/${STOCK_JAR:-MU1316-P5145-stock.jar}"
CP="$STOCK:$TOOLS_DIR/libs/org.osgi.framework-1.10.0.jar:$TOOLS_DIR/libs/org.osgi.util.tracker-1.5.4.jar"
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
mkdir "$OUT/stock" "$OUT/patch"
javac -encoding UTF-8 -cp "$CP" -d "$OUT/stock" "$ROOT/tests/CarPlayStartModeStockControlTest.java"
java -Xverify:all -cp "$OUT/stock:$CP" CarPlayStartModeStockControlTest
javac -encoding UTF-8 -cp "$ROOT/build/carplay_hook.jar:$CP" -d "$OUT/patch" \
    "$ROOT/tests/CarPlayStartModeGateTest.java"
java -Xverify:all -cp "$OUT/patch:$ROOT/build/carplay_hook.jar:$CP" CarPlayStartModeGateTest
