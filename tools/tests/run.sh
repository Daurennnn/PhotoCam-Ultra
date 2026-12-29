#!/bin/bash
# Merge modes on made-up scenes, on a computer. Usage after ./build.sh: tools/tests/run.sh [thnfdjc]
#   t trails · h HDR · n night · f focus · d detail · j JPG from RAW · c low noise. Ends with an error when a result is outside its limits. Results and DNGs go to build/tests.
# FilmSheet.kt draws every film on photos named astronaut.png, coffee.png and night.png in build/tests (bring your own).
set -e; cd "$(dirname "$0")/../.."; mkdir -p build/tests
KOTLIN=${KOTLIN_HOME:-/opt/kotlinc}; AJ=${ANDROID_HOME:-/opt/android-sdk}/platforms/android-35/android.jar
$KOTLIN/bin/kotlinc -no-reflect -classpath build/classes.jar:$AJ -Xfriend-paths=build/classes.jar -d build/tests/t.jar tools/tests/MergeTests.kt
java -Xmx3g -cp build/tests/t.jar:build/classes.jar:$KOTLIN/lib/kotlin-stdlib.jar:$AJ com.photocamultra.MergeTestsKt ${1:-thnfdjc}
