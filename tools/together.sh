#!/usr/bin/env bash
# tools/together.sh [port, as fabric-1.21.1; without: the mod's own]; SERVER_PORT=25600: the server's (25599), to run beside another
# Two clients, Alice and Bob, on a dedicated server (run/): she rummages in storages, he checks that he sees it and
# films it (run-bob/film, run-bob/screenshots). The results are the "[demo]" lines printed at the end.
set -u
cd "$(dirname "$0")/.."
root=$PWD port=${1:-} at=${SERVER_PORT:-25599}
gradle() { if [ -z "$port" ]; then "$root/gradlew" -p "$root" "$1" --console=plain; else "$root/gradlew" -p "$root/ports" ":$port:$1" --console=plain; fi; }
[ -z "$port" ] || cd "ports/$port"
mkdir -p run run-alice run-bob
echo "eula=true" > run/eula.txt
rm -rf run/world
printf "online-mode=false\nserver-port=$at\n"'level-type=minecraft\\:flat\nspawn-protection=0\ndifficulty=peaceful\ngenerate-structures=false\nview-distance=6\nallow-flight=true\n' > run/server.properties
echo "$at" > run-alice/server-port.txt
echo "$at" > run-bob/server-port.txt
python -I - <<'P'
import hashlib, json, uuid
def offline(name):
    h = bytearray(hashlib.md5(("OfflinePlayer:" + name).encode()).digest())
    h[6], h[8] = h[6] & 0x0f | 0x30, h[8] & 0x3f | 0x80
    return str(uuid.UUID(bytes=bytes(h)))
json.dump([{"uuid": offline(n), "name": n, "level": 4, "bypassesPlayerLimit": False} for n in ("Alice", "Bob")], open("run/ops.json", "w"))
P
: > run/console.in
rm -f run-bob/again
serve() {
  tail -f run/console.in | gradle runServer > run/server.out 2>&1 &
  for _ in $(seq 150); do grep -q 'Done (' run/server.out && return; sleep 2; done
  echo "the server did not start"
  tail -40 run/server.out
  exit 1
}
halt() {
  echo stop >> run/console.in
  sleep 10
  echo >> run/console.in # the feeding tail ends on its next write
}
serve
gradle runAlice > run/alice.out 2>&1 & A=$!
sleep 15
gradle runBob > run/bob.out 2>&1 & B=$!
wait $A $B
halt
grep -hE '\[demo\] (PASS|FAIL|finished)|film done' run-alice/logs/latest.log run-bob/logs/latest.log
# the server once more, on the same world: it remembers how the items lay
sleep 5
: > run/console.in
: > run/server.out
serve
touch run-bob/again
gradle runBob > run/bob.out 2>&1
rm -f run-bob/again
halt
grep -hE '\[demo\] (PASS|FAIL|finished)' run-bob/logs/latest.log
