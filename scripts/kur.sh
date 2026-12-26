#!/usr/bin/env sh
# Dalga'yı TV'ye kurar ve ana ekran yapar.
# Kullanım: scripts/kur.sh <TV-IP> [apk] [--koruma]
set -eu
IP="${1:?Kullanım: scripts/kur.sh <TV-IP> [apk] [--koruma]}"; shift
APK="app/build/outputs/apk/release/app-release.apk"; GUARD=0
for a in "$@"; do case "$a" in --koruma) GUARD=1 ;; *) APK="$a" ;; esac; done
PKG=tv.dalga.launcher
SVC="$PKG/$PKG.HomeGuardService"
case "$IP" in *:*) TV="$IP" ;; *) TV="$IP:5555" ;; esac

adb connect "$TV"
echo "TV ekranında izin penceresi çıkarsa onaylayın."
adb -s "$TV" wait-for-device
adb -s "$TV" install -r "$APK"
# Kodu kurulumda makine koduna çevirir; ilk açılıştan itibaren akıcı çalışır.
adb -s "$TV" shell cmd package compile -m speed -f $PKG
adb -s "$TV" shell cmd package set-home-activity $PKG/.HomeActivity

if [ "$GUARD" = 1 ]; then
    CUR=$(adb -s "$TV" shell settings get secure enabled_accessibility_services | tr -d '\r')
    case "$CUR" in
        *"$SVC"*) ;;
        null|"") adb -s "$TV" shell settings put secure enabled_accessibility_services "$SVC" ;;
        *) adb -s "$TV" shell settings put secure enabled_accessibility_services "$CUR:$SVC" ;;
    esac
    adb -s "$TV" shell settings put secure accessibility_enabled 1
fi
adb -s "$TV" shell am start -n $PKG/.HomeActivity
echo "Tamam. Kumandadan Ana Ekran tuşuna basıp deneyin."
