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
mkdir -p out/{classes,dex,gen,pc-test}
artifact='com/google/zxing/core/3.5.4/core-3.5.4.jar'
rm -f out/zxing.jar
for base in https://maven-central.storage-download.googleapis.com/maven2 https://repo.maven.apache.org/maven2 https://repo1.maven.org/maven2; do
  if curl --connect-timeout 10 --max-time 55 -fsSL "$base/$artifact" -o out/zxing.jar; then
    break
  fi
done
echo '71de5d89341b5fcf5dd89da7f44e84d825d0e084cdf3ec77c9abe26b0f0ceb13  out/zxing.jar' | sha256sum -c -
javac -encoding UTF-8 --release 8 -cp out/zxing.jar -d out/pc-test src/AccessCode.java pc/DesktopQr.java
java -Djava.awt.headless=true -cp out/pc-test:out/zxing.jar com.kamay.admin.DesktopQr --sample
"$bt/aapt2" compile --dir res -o out/res.zip
"$bt/aapt2" link -A assets -I "$api" -o out/base.apk --manifest AndroidManifest.xml --java out/gen \
  --min-sdk-version 26 --target-sdk-version 35 --version-code "$version" --version-name "1.0.$version" out/res.zip
javac -encoding UTF-8 --release 8 -classpath "$api:out/zxing.jar" -d out/classes src/*.java out/gen/com/kamay/admin/R.java
jar cf out/code.jar -C out/classes .
"$bt/d8" --min-api 26 --release --lib "$api" --output out/dex out/code.jar out/zxing.jar
(cd out/dex && zip -q -0 ../base.apk classes.dex)
"$bt/zipalign" -f -p 4 out/base.apk out/KAMAY-Admin-unsigned.apk
"$bt/aapt" dump badging out/KAMAY-Admin-unsigned.apk | grep -E '^(package|sdkVersion|targetSdkVersion|uses-permission|launchable-activity):'
