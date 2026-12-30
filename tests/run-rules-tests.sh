#!/usr/bin/env bash
# Tests JVM de la reconnaissance des ecrans (aucune dependance Android). JDK 17+ requis.
set -euo pipefail
cd "$(dirname "$0")/.."
OUT=$(mktemp -d)
JAVAC="javac"
command -v javac >/dev/null || JAVAC="java -m jdk.compiler/com.sun.tools.javac.Main"
$JAVAC -encoding UTF-8 -d "$OUT" app/src/main/java/mg/turbobot/Rules.java tests/mg/turbobot/RulesFlowTest.java
java -cp "$OUT" mg.turbobot.RulesFlowTest
$JAVAC -encoding UTF-8 -d "$OUT" app/src/main/java/mg/turbobot/UrlTools.java tests/mg/turbobot/UrlToolsTest.java
java -cp "$OUT" mg.turbobot.UrlToolsTest
$JAVAC -encoding UTF-8 -d "$OUT" app/src/main/java/mg/turbobot/Resilience.java tests/mg/turbobot/ResilienceTest.java
java -cp "$OUT" mg.turbobot.ResilienceTest
$JAVAC -encoding UTF-8 -d "$OUT" app/src/main/java/mg/turbobot/MemGov.java tests/mg/turbobot/MemGovTest.java
java -cp "$OUT" mg.turbobot.MemGovTest
