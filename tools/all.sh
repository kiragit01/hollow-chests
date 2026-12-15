#!/usr/bin/env bash
# Every build's two players on a server and its demo; then the Fabric ones' jars with Iris, Sodium and shaders.
# tools/all.sh [port ...]: only these ("" is the mod's own). JOBS=3: how many ports run at once (each its own server
# port); 1: one after another. Each port's lines are printed together, in order, when all are done.
cd "$(dirname "$0")/.."
[ $# -gt 0 ] || set -- "" fabric-1.20.1 forge-1.20.1 fabric-1.21.1 neoforge-26.4 fabric-26.4
jobs=${JOBS:-3} # 6 at once was too much here: a two-player test fell behind (17 fps)
out=$(mktemp -d)
# built first, once: the runs side by side then only start the game, none of them compiles into what another reads
./gradlew build -q --console=plain > "$out/build.txt" 2>&1 && ./gradlew -p ports build -q --console=plain >> "$out/build.txt" 2>&1 \
    || { echo "the build failed"; tail -30 "$out/build.txt"; exit 1; }

side_by_side() { # $1: what to run for each port, given the port and its number
  local n=0
  for p in "${ports[@]}"; do
    while [ "$(jobs -rp | wc -l)" -ge "$jobs" ]; do wait -n; done
    "$1" "$p" "$n" > "$out/$1.$n.txt" 2>&1 &
    n=$((n + 1))
  done
  wait
  n=0
  for p in "${ports[@]}"; do cat "$out/$1.$n.txt"; n=$((n + 1)); done
}
both() {
  echo "== ${1:-neoforge-1.21.1}"
  SERVER_PORT=$((25600 + $2)) bash tools/together.sh "$1" | grep -oE "(PASS|FAIL) .*|finished.*|did not start" | cut -c1-200
  bash tools/demo.sh "$1" | tail -12 | cut -c1-260
}
shaders() {
  echo "== $1, the jar, shaders"
  PROD=1 bash tools/demo.sh "$1" -Pchest3d_shaders=true | tail -12 | cut -c1-260
}
ports=("$@")
side_by_side both
ports=()
for p in "$@"; do case $p in fabric*) ports+=("$p");; esac; done
[ ${#ports[@]} -eq 0 ] || side_by_side shaders
rm -rf "$out"
