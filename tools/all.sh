#!/usr/bin/env bash
# Every build's demo and its two players on a server, one after another; the Fabric ones' jars with Iris, Sodium and shaders too.
cd "$(dirname "$0")/.."
ports="fabric-1.20.1 forge-1.20.1 fabric-1.21.1 neoforge-26.4 fabric-26.4"
for p in "" $ports; do
  echo "== ${p:-neoforge-1.21.1}"
  bash tools/together.sh "$p" | grep -oE "(PASS|FAIL) .*|finished.*" | cut -c1-200
  bash tools/demo.sh "$p" | tail -12 | cut -c1-260
done
for p in $ports; do case $p in fabric*) echo "== $p, the jar, shaders"; PROD=1 bash tools/demo.sh $p -Pchest3d_shaders=true | tail -12 | cut -c1-260;; esac; done
