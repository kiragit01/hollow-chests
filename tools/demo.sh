#!/usr/bin/env bash
# The demo of a port, to its end: tools/demo.sh fabric-1.21.1 [gradle switches]; without a name, the mod's own.
# PROD=1: in the game as players have it, with the jar they get (the Fabric ports; run-prod).
# Prints what failed; the screenshots are in its run-demo/screenshots.
cd "$(dirname "$0")/.."
port=${1:-}; shift
if [ -z "$port" ]; then dir=.; task=(runDemo); else dir=ports/$port; task=(-p ports ":$port:runDemo"); fi
if [ -n "${PROD:-}" ]; then run=run-prod task=(-p ports ":$port:runProdDemo" -Pchest3d_demo_jar=true); else run=run-demo; fi
mkdir -p "$dir/$run"
rm -f "$dir/$run/logs/latest.log"
timeout 900 ./gradlew "${task[@]}" -Pchest3d_demo_exit=true "$@" --console=plain > "$dir/$run/out.txt" 2>&1
grep -hE '\[demo\] (FAIL|finished)' "$dir/$run/logs/latest.log" 2>/dev/null || tail -40 "$dir/$run/out.txt"
echo "passed: $(grep -c '\[demo\] PASS' "$dir/$run/logs/latest.log")"
