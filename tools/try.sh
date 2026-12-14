#!/usr/bin/env bash
# tools/demo.sh, given up as soon as the game has crashed or stands at an error: tools/try.sh port [gradle switches]
cd "$(dirname "$0")/.."
dir=ports/$1/$([ -n "${PROD:-}" ] && echo run-prod || echo run-demo)
mkdir -p "$dir"; rm -rf "$dir/logs" "$dir/crash-reports" "$dir/out.txt"
bash tools/demo.sh "$@" > "$dir/result.txt" 2>&1 & job=$!
for _ in $(seq 180); do
  kill -0 $job 2>/dev/null || break
  sleep 3
  if grep -qsE 'FATAL|crash report' "$dir/logs/latest.log" || ls "$dir"/crash-reports/* >/dev/null 2>&1; then
    sleep 3
    head -60 "$dir"/crash-reports/* 2>/dev/null || grep -E 'ERROR|FATAL|Caused' "$dir/logs/latest.log" | head -20
    break
  fi
done
kill -0 $job 2>/dev/null && { echo "still at:"; tail -4 "$dir/logs/latest.log"; }
cat "$dir/result.txt"
