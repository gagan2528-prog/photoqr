#!/usr/bin/env bash
# Android Studio ton bina APK banaun lai (Ubuntu):
# sudo apt install default-jdk android-sdk-platform-23 aapt apksigner zipalign dalvik-exchange libzxing-core-java zip
set -euo pipefail
cd "$(dirname "$0")"
SDK_JAR=/usr/lib/android-sdk/platforms/android-23/android.jar
ZXING=/usr/share/java/core.jar
OUT=build-apt
rm -rf "$OUT"
mkdir -p "$OUT/classes"
sed 's|<manifest |<manifest package="org.photoqr.app" android:versionCode="1" android:versionName="0.1" |' \
  app/src/main/AndroidManifest.xml > "$OUT/AndroidManifest.xml"
javac -nowarn --release 8 -cp "$SDK_JAR:$ZXING" -d "$OUT/classes" app/src/main/java/org/photoqr/app/*.java
dalvik-exchange --dex --min-sdk-version=24 --output="$OUT/classes.dex" "$OUT/classes" "$ZXING"
aapt package -f -M "$OUT/AndroidManifest.xml" -I "$SDK_JAR" \
  --min-sdk-version 24 --target-sdk-version 33 -F "$OUT/unsigned.apk"
(cd "$OUT" && zip -q unsigned.apk classes.dex)
zipalign -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
KEY=debug.keystore
[ -f "$KEY" ] || keytool -genkeypair -keystore "$KEY" -storepass android -keypass android \
  -alias debug -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=PhotoQR Debug"
apksigner sign --ks "$KEY" --ks-pass pass:android --out "$OUT/PhotoQR-debug.apk" "$OUT/aligned.apk"
apksigner verify "$OUT/PhotoQR-debug.apk"
echo "APK: $OUT/PhotoQR-debug.apk"
