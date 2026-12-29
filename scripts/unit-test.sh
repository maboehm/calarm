#!/bin/zsh
# Runs unit tests in one process (Gradle's own test runner needs localhost connections, blocked in the sandbox).
cd "${0:a:h}/.." && . scripts/env.sh
g -q :app:compileDebugUnitTestKotlin || exit 1
jars=$(find .tooling/gradle-home -name '*.jar' | grep -E '/(kotlin-stdlib-2[0-9.]*|junit-4[0-9.]*|hamcrest-core[0-9.-]*|kotlinx-serialization-(core|json)-jvm-[0-9.]*)\.jar$' | tr '\n' ':')
# Only debug classes: those of an older release build would hide the current ones.
classes=$(find app/build -type d -path '*lasses*' -name de | grep -i debug | sed 's#/de$##' | tr '\n' ':')
java -cp "$classes$jars" org.junit.runner.JUnitCore de.maboehm.calarm.PlannerTest
