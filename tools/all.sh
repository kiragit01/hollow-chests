#!/usr/bin/env bash
# Every build's two players on a server and its demo, one after another; then the Fabric ones' jars with Iris, Sodium and shaders.
# tools/all.sh [port ...]: only these ("" is the mod's own).
cd "$(dirname "$0")/.."
[ $# -gt 0 ] || set -- "" fabric-1.20.1 forge-1.20.1 fabric-1.21.1 neoforge-26.4 fabric-26.4
for p in "$@"; do
  echo "== ${p:-neoforge-1.21.1}"
  bash tools/together.sh "$p" | grep -oE "(PASS|FAIL) .*|finished.*|did not start" | cut -c1-200
  bash tools/demo.sh "$p" | tail -12 | cut -c1-260
done
for p in "$@"; do case $p in fabric*) echo "== $p, the jar, shaders"; PROD=1 bash tools/demo.sh $p -Pchest3d_shaders=true | tail -12 | cut -c1-260;; esac; done
