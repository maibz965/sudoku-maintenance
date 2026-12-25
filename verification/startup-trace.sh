#!/bin/zsh
# Runs the app under jdb with the breakpoints in startup-breakpoints.txt and logs every hit (check S0).
# Usage: ./verification/startup-trace.sh   (from the project root; the window closes after ~20 s)
set -e
ROOT=$(cd "$(dirname "$0")/.." && pwd)
OUT="$ROOT/verification/out"; mkdir -p "$OUT"
cd "$ROOT"
./mvnw -q compile
./mvnw -q dependency:build-classpath -Dmdep.outputFile="$OUT/cp.txt"
MP="target/classes:$(tr ':' '\n' < "$OUT/cp.txt" | grep openjfx | paste -sd: -)"
java -agentlib:jdwp=transport=dt_socket,server=y,suspend=y,address=127.0.0.1:5055 \
  --module-path "$MP" -m view.sudoku/start.SudokuApplication > "$OUT/app.out" 2>&1 &
JPID=$!
sleep 2
{ cat verification/startup-breakpoints.txt; sleep 20; echo quit; } \
  | jdb -attach 127.0.0.1:5055 -sourcepath src/main/java > "$OUT/startup-trace.txt" 2>&1
kill $JPID 2>/dev/null || true
grep 'Breakpoint hit' "$OUT/startup-trace.txt"
