#!/bin/bash
# Ubuntu: sudo apt install aapt apksigner zipalign dalvik-exchange libandroid-23-java default-jdk-headless
# Signing: set KEYSTORE (path) and KEYSTORE_PASSWORD. Without them, a throwaway key is used.
set -e
cd "$(dirname "$0")"
JAR=${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}
rm -rf out && mkdir -p out/stubs out/classes
javac -nowarn -Xlint:-options --release 8 -cp "$JAR" -d out/stubs $(find stubs -name '*.java')
javac -nowarn -Xlint:-options --release 8 -encoding UTF-8 -cp "$JAR:out/stubs" -d out/classes $(find src -name '*.java')
dalvik-exchange --dex --min-sdk-version=26 --output=out/classes.dex out/classes
aapt package -f -M AndroidManifest.xml -S res -A assets -I "$JAR" -F out/raw.apk
(cd out && aapt add raw.apk classes.dex >/dev/null)
zipalign -f -p 4 out/raw.apk out/aligned.apk
if [ -z "$KEYSTORE" ]; then
  echo "No KEYSTORE set: signing with a throwaway key. This build cannot update an installed one."
  KEYSTORE=out/test.jks
  export KEYSTORE_PASSWORD=throwaway
  keytool -genkeypair -keystore "$KEYSTORE" -storepass:env KEYSTORE_PASSWORD -alias noads -keyalg RSA -keysize 2048 -validity 10000 -dname CN=NoAds-test
fi
export KEYSTORE_PASSWORD
apksigner sign --ks "$KEYSTORE" --ks-pass env:KEYSTORE_PASSWORD --out NetflixNoAds.apk out/aligned.apk
rm -f NetflixNoAds.apk.idsig
apksigner verify --print-certs NetflixNoAds.apk
