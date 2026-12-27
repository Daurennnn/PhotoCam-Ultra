#!/bin/bash
# Builds PhotoCam Ultra without Gradle, using the Android SDK tools and kotlinc directly.
set -euo pipefail
cd "$(dirname "$0")"
# Where the tools are: the usual variables, or the places used on the author's machine.
SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/android-sdk}}
BT=$SDK/build-tools/35.0.0
JAR=$SDK/platforms/android-35/android.jar
KOTLIN=${KOTLIN_HOME:-/opt/kotlinc}
for f in "$BT/aapt2" "$JAR" "$KOTLIN/bin/kotlinc"; do [ -e "$f" ] || { echo "missing: $f - set ANDROID_HOME and KOTLIN_HOME, or use Gradle (see docs/HOW_IT_WAS_MADE.md)"; exit 1; }; done
OUT=build
VERSION_CODE=${VERSION_CODE:-1}
VERSION_NAME=${VERSION_NAME:-0.1}
rm -rf $OUT && mkdir -p $OUT/res $OUT/dex

# APP_ID: the app's identity on phones, from its first name (RAW Lab). Never change it for official builds, or updates and settings
# are lost. For your own version choose another one: APP_ID=org.example.mycamera ./build.sh
APP_ID=${APP_ID:-com.rawlab.camera}
echo "[1/5] resources"
sed "s/\${applicationId}/$APP_ID/g; s/<manifest /<manifest package=\"com.photocamultra\" /" app/src/main/AndroidManifest.xml > $OUT/AndroidManifest.xml
$BT/aapt2 compile --dir app/src/main/res -o $OUT/res/res.zip
$BT/aapt2 link -o $OUT/base.apk -I $JAR --manifest $OUT/AndroidManifest.xml \
  --rename-manifest-package $APP_ID --min-sdk-version 29 --target-sdk-version 34 --version-code $VERSION_CODE --version-name $VERSION_NAME \
  -A app/src/main/assets $OUT/res/res.zip

echo "[2/5] kotlin"
$KOTLIN/bin/kotlinc -no-jdk -no-reflect -jvm-target 17 -classpath $JAR -d $OUT/classes.jar \
  $(find app/src/main/java -name '*.kt') 2>&1 | grep -v "^warning" | tee $OUT/kotlin.log || true
! grep -q "error:" $OUT/kotlin.log || { echo "kotlin compile failed"; exit 1; }
[ -f $OUT/classes.jar ] || { echo "kotlin compile failed"; exit 1; }

# R8 removes unused code and optimises the rest: smaller app, faster start and faster pixel loops.
# Names are kept (tools/r8.pro), but small classes are merged into each other: if a crash report
# looks odd, translate it with build/mapping.txt (class com.android.tools.r8.retrace.Retrace in d8.jar). NO_R8=1 builds plainly, for comparing.
echo "[3/5] optimise and dex"
if [ -n "${NO_R8:-}" ]; then
  $BT/d8 --release --min-api 29 --lib $JAR --output $OUT/dex $OUT/classes.jar $KOTLIN/lib/kotlin-stdlib.jar
else
  java -Xmx2g -cp $BT/lib/d8.jar com.android.tools.r8.R8 --release --min-api 29 --lib $JAR --pg-conf tools/r8.pro --pg-map-output $OUT/mapping.txt \
    --output $OUT/dex $OUT/classes.jar $KOTLIN/lib/kotlin-stdlib.jar 2>&1 | grep -v "^Picked up\|kotlin.Metadata\|^warning\|^Warning\|^  *Kotlin\|^info\|^Info" || true
fi
[ -f $OUT/dex/classes.dex ] || { echo "dex failed"; exit 1; }

echo "[4/5] package"
cp $OUT/base.apk $OUT/unsigned.apk
(cd $OUT/dex && zip -q -j ../unsigned.apk classes*.dex)
$BT/zipalign -f -p 4 $OUT/unsigned.apk $OUT/aligned.apk

echo "[5/5] sign"
# The key stays outside the project. SIGNING points to a file with KEYSTORE, KEY_ALIAS and KEY_PASS.
# Without it, a throwaway key is made: fine for trying the app, but such an APK can't update an installed official one.
SIGNING=${SIGNING:-$HOME/signing/signing.env}
if [ -f "$SIGNING" ]; then . "$SIGNING"
else
  echo "      no signing key: using a throwaway one"; KEYSTORE=$OUT/debug.jks; KEY_ALIAS=debug; KEY_PASS=android
  keytool -genkeypair -keystore $KEYSTORE -storepass $KEY_PASS -keypass $KEY_PASS -alias $KEY_ALIAS -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Debug" 2>/dev/null
fi
export KEY_PASS
$BT/apksigner sign --ks "$KEYSTORE" --ks-pass env:KEY_PASS --key-pass env:KEY_PASS --ks-key-alias "$KEY_ALIAS" \
  --out $OUT/PhotoCamUltra.apk $OUT/aligned.apk
$BT/apksigner verify $OUT/PhotoCamUltra.apk && ls -la $OUT/PhotoCamUltra.apk
[ -n "${SKIP_COMPAT:-}" ] || python3 -I tools/check_compat.py
