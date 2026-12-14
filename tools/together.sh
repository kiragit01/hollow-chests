#!/usr/bin/env bash
# tools/together.sh [port, as fabric-1.21.1; without: the mod's own]
# Two clients, Alice and Bob, on a dedicated server (run/): she rummages in storages, he checks that he sees it and
# films it (run-bob/film, run-bob/screenshots). The results are the "[demo]" lines printed at the end.
set -u
cd "$(dirname "$0")/.."
root=$PWD port=${1:-}
gradle() { if [ -z "$port" ]; then "$root/gradlew" -p "$root" "$1" --console=plain; else "$root/gradlew" -p "$root/ports" ":$port:$1" --console=plain; fi; }
[ -z "$port" ] || cd "ports/$port"
mkdir -p run run-alice run-bob
echo "eula=true" > run/eula.txt
rm -rf run/world
printf 'online-mode=false\nserver-port=25599\nlevel-type=minecraft\\:flat\nspawn-protection=0\ndifficulty=peaceful\ngenerate-structures=false\nview-distance=6\nallow-flight=true\n' > run/server.properties
python -I - <<'P'
import hashlib, json, uuid
def offline(name):
    h = bytearray(hashlib.md5(("OfflinePlayer:" + name).encode()).digest())
    h[6], h[8] = h[6] & 0x0f | 0x30, h[8] & 0x3f | 0x80
    return str(uuid.UUID(bytes=bytes(h)))
json.dump([{"uuid": offline(n), "name": n, "level": 4, "bypassesPlayerLimit": False} for n in ("Alice", "Bob")], open("run/ops.json", "w"))
P
: > run/console.in
tail -f run/console.in | gradle runServer > run/server.out 2>&1 &
for _ in $(seq 150); do grep -q 'Done (' run/server.out && break; sleep 2; done
if ! grep -q 'Done (' run/server.out; then
  echo "the server did not start"
  tail -40 run/server.out
  exit 1
fi
gradle runAlice > run/alice.out 2>&1 & A=$!
sleep 15
gradle runBob > run/bob.out 2>&1 & B=$!
wait $A $B
echo stop >> run/console.in
sleep 10
echo >> run/console.in # the feeding tail ends on its next write
grep -hE '\[demo\] (PASS|FAIL|finished)|film done' run-alice/logs/latest.log run-bob/logs/latest.log
