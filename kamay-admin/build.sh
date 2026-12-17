#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
version="${1:-1}"
[[ $version =~ ^[0-9]+$ ]]
sdk="${ANDROID_HOME:?Necesitas el SDK de Android}"
bt="$sdk/build-tools/35.0.0"
api="$sdk/platforms/android-35/android.jar"
if [[ ! -x "$bt/aapt2" || ! -f "$api" ]]; then
  "$sdk/cmdline-tools/latest/bin/sdkmanager" --install 'build-tools;35.0.0' 'platforms;android-35'
fi
mkdir -p out/{classes,dex,gen}
"$bt/aapt2" compile --dir res -o out/res.zip
"$bt/aapt2" link -I "$api" -o out/base.apk --manifest AndroidManifest.xml --java out/gen \
  --min-sdk-version 26 --target-sdk-version 35 --version-code "$version" --version-name "1.0.$version" out/res.zip
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$api" -d out/classes src/*.java out/gen/com/kamay/admin/R.java
jar cf out/code.jar -C out/classes .
"$bt/d8" --min-api 26 --release --lib "$api" --output out/dex out/code.jar
(cd out/dex && zip -q -0 ../base.apk classes.dex)
"$bt/zipalign" -f -p 4 out/base.apk out/KAMAY-Admin-unsigned.apk
"$bt/aapt" dump badging out/KAMAY-Admin-unsigned.apk | grep -E '^(package|sdkVersion|targetSdkVersion|uses-permission|launchable-activity):'
