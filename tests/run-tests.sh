#!/usr/bin/env bash
# Tests JVM de la licence (aucune dependance Android). Necessite un JDK 17+ (javac).
set -euo pipefail
cd "$(dirname "$0")/.."
OUT=$(mktemp -d)
JAVAC="javac"
command -v javac >/dev/null || JAVAC="java -m jdk.compiler/com.sun.tools.javac.Main"
SRC=app/src/main/java/mg/turbobot
$JAVAC -encoding UTF-8 -d "$OUT" "$SRC/LicenseCodec.java" "$SRC/LicenseLogic.java" "$SRC/NetTime.java" \
      tests/mg/turbobot/LicenseCodecTest.java tests/mg/turbobot/LicenseLogicTest.java tests/mg/turbobot/ProductBindingTest.java
java -cp "$OUT" mg.turbobot.LicenseCodecTest
java -cp "$OUT" mg.turbobot.LicenseLogicTest
java -cp "$OUT" mg.turbobot.ProductBindingTest
$JAVAC -encoding UTF-8 -d "$OUT" "$SRC/LicenseCodec.java" "$SRC/UpdateLogic.java" tests/mg/turbobot/UpdateLogicTest.java
java -cp "$OUT" mg.turbobot.UpdateLogicTest
