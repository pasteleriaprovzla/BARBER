#!/usr/bin/env bash
# Work only on an isolated copy, with no Internet permission or actual accounts.
set -euo pipefail
work="$(mktemp -d)"
cp -r kamay-admin/{AndroidManifest.xml,build.sh,pc,res,src,assets} "$work/"
cp kamay-admin/qa/{Alerts,Smoke}.java "$work/src/"
cd "$work"
python3 - <<'PY'
from pathlib import Path
p=Path("src/AdminApi.java")
s=p.read_text()
s=s[:s.index("        String action=payload")]+"        return Smoke.fake(payload);\n    }\n}\n"
s=s.replace("https://lzeulzoztkpljvqjdxak.supabase.co/functions/v1/kamay-admin","")
p.write_text(s)
p=Path("AndroidManifest.xml")
p.write_text(p.read_text().split('    <service')[0]+p.read_text().split('</service>')[1])
s=p.read_text().replace('<uses-permission android:name="android.permission.INTERNET"/>','').replace('<application ','<application android:debuggable="true" ').replace('</manifest>','<instrumentation android:name=".Smoke" android:targetPackage="com.kamay.admin"/></manifest>')
p.write_text(s)
PY
bash build.sh 1
bt="$ANDROID_HOME/build-tools/35.0.0"
keytool -genkeypair -alias test -storepass android -keypass android -keystore test.jks -keyalg RSA -dname 'CN=Disposable' -validity 1
"$bt/apksigner" sign --ks test.jks --ks-pass pass:android out/KAMAY-Admin-unsigned.apk
sdk="$ANDROID_HOME/cmdline-tools/latest/bin"
image='system-images;android-34;default;x86_64'
"$sdk/sdkmanager" --install "$image" 'emulator' 'platform-tools' > install.log
export PATH="$ANDROID_HOME/platform-tools:$PATH"
adb version
adb start-server
export ANDROID_USER_HOME="$work/android"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"
echo no | "$sdk/avdmanager" create avd --force --name test --path "$ANDROID_AVD_HOME/test.avd" --package "$image" --device pixel_5
if [[ ! -f "$ANDROID_AVD_HOME/test.ini" ]]; then
  printf 'avd.ini.encoding=UTF-8\npath=%s/test.avd\ntarget=android-34\n' "$ANDROID_AVD_HOME" > "$ANDROID_AVD_HOME/test.ini"
fi
test -f "$ANDROID_AVD_HOME/test.avd/config.ini"
"$ANDROID_HOME/emulator/emulator" -list-avds
sudo setfacl -m u:"$USER":rw /dev/kvm || sudo chown "$USER" /dev/kvm
"$ANDROID_HOME/emulator/emulator" -avd test -no-window -no-snapshot -no-boot-anim -no-audio -no-metrics -gpu swiftshader_indirect -cores 2 -memory 2048 > "$work/emu.log" 2>&1 &
pid=$!
trap 'kill "$pid" || true' EXIT
for i in $(seq 1 100);do
  if ! kill -0 "$pid" 2>/dev/null;then tail -30 "$work/emu.log";exit 1;fi
  if [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]];then break;fi
  sleep 2
done
if [[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" != 1 ]]; then
  tail -40 "$work/emu.log"
  exit 1
fi
adb shell input keyevent 82
adb install -t out/KAMAY-Admin-unsigned.apk
mkdir -p "$GITHUB_WORKSPACE/qa-output"
timeout 90 adb shell am instrument -w com.kamay.admin/.Smoke | tee test.log
for photo in directory detail access long chat news request;do
  adb exec-out run-as com.kamay.admin cat "files/$photo.png" > "$GITHUB_WORKSPACE/qa-output/$photo.png" || true
done
if ! grep -q 'KAMAY=PASS' test.log;then adb logcat -d -t 300 |grep -A10 -E 'FATAL EXCEPTION|AndroidRuntime' || true;exit 1;fi
