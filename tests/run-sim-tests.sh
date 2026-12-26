#!/usr/bin/env bash
# Simulateur de flux : fait tourner les VRAIES methodes du service (X commentaires, capture, selecteur, Facebook...) sur des ecrans simules,
# avec un faux Android (tests/sim/fakes). Aucun telephone requis. Necessite android.jar (stubs) et le stub R.java comme run-rules-tests.sh.
# Usage : bash tests/run-sim-tests.sh [chemin-android.jar] [chemin-R.java]
set -e
HERE="$(cd "$(dirname "$0")/.." && pwd)"
JAR="${1:-${ANDROID_JAR:-}}"
RJ="${2:-${R_STUB:-}}"
if [ -z "$JAR" ] || [ ! -f "$JAR" ]; then echo "android.jar introuvable : passez-le en argument ou ANDROID_JAR" ; exit 2; fi
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
mkdir -p "$OUT/app" "$OUT/fakes" "$OUT/test"
SRC=$(find "$HERE/app/src/main/java" -name '*.java')
if [ -n "$RJ" ] && [ -f "$RJ" ]; then SRC="$SRC $RJ"; fi
javac --release 17 -nowarn -encoding UTF-8 -cp "$JAR" -d "$OUT/app" $SRC 2>&1 | grep -v "^Picked up\|^Note:" || true
javac --release 17 -nowarn -encoding UTF-8 -cp "$JAR" -d "$OUT/fakes" $(find "$HERE/tests/sim/fakes" -name '*.java') 2>&1 | grep -v "^Picked up\|^Note:" || true
javac --release 17 -nowarn -encoding UTF-8 -cp "$OUT/fakes:$OUT/app:$JAR" -d "$OUT/test" "$HERE/tests/sim/FlowSim.java" "$HERE/tests/sim/Phone.java" "$HERE/tests/sim/E2ESim.java" "$HERE/tests/sim/PagerSim.java" "$HERE/tests/sim/IgLikeSim.java" "$HERE/tests/sim/IgFollowSim.java" 2>&1 | grep -v "^Picked up\|^Note:" || true
RC=0
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$OUT/test:$OUT/fakes:$OUT/app:$JAR" mg.turbobot.FlowSim "${SIM_LABEL:-courant}" 2>&1 | grep -v "^Picked up" || RC=1
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$OUT/test:$OUT/fakes:$OUT/app:$JAR" mg.turbobot.E2ESim 2>&1 | grep -v "^Picked up" || RC=1
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$OUT/test:$OUT/fakes:$OUT/app:$JAR" mg.turbobot.PagerSim 2>&1 | grep -v "^Picked up" || RC=1
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$OUT/test:$OUT/fakes:$OUT/app:$JAR" mg.turbobot.IgLikeSim 2>&1 | grep -v "^Picked up" || RC=1
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$OUT/test:$OUT/fakes:$OUT/app:$JAR" mg.turbobot.IgFollowSim 2>&1 | grep -v "^Picked up" || RC=1
exit $RC
