#!/usr/bin/env bash
# Starts an Android emulator and tries the app on it (tests/emulator.py), for GitHub's Linux computers.
#   tests/emulator.sh <Android's API level> <app.apk> <folder for pictures>
set -euo pipefail

api="$1" app="$2" pictures="$3"
image="system-images;android-$api;google_apis;x86_64"
tools="$ANDROID_HOME/cmdline-tools/latest/bin"
[[ $api -lt 28 ]] && image="system-images;android-$api;google_apis;x86"

# Without this the emulator can't use the computer's own virtualization, and takes many minutes to start.
echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm.rules
sudo udevadm control --reload-rules
sudo udevadm trigger --name-match=kvm

yes 2>/dev/null | "$tools/sdkmanager" --install platform-tools emulator "$image" > /dev/null || true
echo no | "$tools/avdmanager" create avd --force --name phone --package "$image" --device pixel_4
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
adb start-server
emulator -avd phone -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 3072 \
    > emulator.log 2>&1 &
phone=$!
# Without this the step never ends: GitHub waits for everything it started.
trap 'code=$?; kill $phone 2>/dev/null || true; adb kill-server || true; [[ $code == 0 ]] || tail -40 emulator.log' EXIT
timeout 420 adb wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done'
adb shell 'settings put global window_animation_scale 0; settings put global transition_animation_scale 0;
  settings put global animator_duration_scale 0; input keyevent 82'

# Port 80 needs root on the computer. The box is only at port 80, so the test's is too.
sudo sysctl -q net.ipv4.ip_unprivileged_port_start=80
timeout 900 python3 -u tests/emulator.py "$app" "$pictures"
