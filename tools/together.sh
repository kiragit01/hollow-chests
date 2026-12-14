#!/usr/bin/env bash
# Two clients, Alice and Bob, on a dedicated server (run/): she rummages in storages, he checks that he sees it and
# films it (run-bob/film, run-bob/screenshots). The results are the "[demo]" lines printed at the end.
set -u
cd "$(dirname "$0")/.."
mkdir -p run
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
tail -f run/console.in | ./gradlew runServer --console=plain > run/server.out 2>&1 &
for _ in $(seq 150); do grep -q 'Done (' run/server.out && break; sleep 2; done
if ! grep -q 'Done (' run/server.out; then
  echo "the server did not start"
  tail -40 run/server.out
  exit 1
fi
timeout 600 ./gradlew runAlice --console=plain > run/alice.out 2>&1 & A=$!
sleep 15
timeout 600 ./gradlew runBob --console=plain > run/bob.out 2>&1 & B=$!
wait $A $B
echo stop >> run/console.in
sleep 10
echo >> run/console.in # the feeding tail ends on its next write
grep -hE '\[demo\] (PASS|FAIL|finished)|film done' run-alice/logs/latest.log run-bob/logs/latest.log
