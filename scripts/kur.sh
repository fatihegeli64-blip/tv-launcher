#!/usr/bin/env sh
# Eftv'yi TV'ye kurar ve ana ekran yapar.
# Kullanım: scripts/kur.sh <TV-IP> [apk]
set -eu
IP="${1:?Kullanım: scripts/kur.sh <TV-IP> [apk]}"
APK="${2:-app/build/outputs/apk/release/app-release.apk}"
PKG=tv.dalga.launcher
SVC="$PKG/$PKG.HomeGuardService"

case "$IP" in
    emulator-*) TV="$IP" ;;
    *:*) TV="$IP"; adb connect "$TV" ;;
    *) TV="$IP:5555"; adb connect "$TV" ;;
esac
echo "TV ekranında izin penceresi çıkarsa onaylayın."
adb -s "$TV" wait-for-device
adb -s "$TV" install -r "$APK"

# "Senin için" satırı için içerik listesini okuma izni. Desteklemeyen TV'de sessizce geçilir.
adb -s "$TV" shell pm grant $PKG android.permission.READ_TV_LISTINGS 2>/dev/null || true

echo "Makine koduna derleniyor, birkaç dakika sürebilir..."
adb -s "$TV" shell cmd package compile -m speed -f $PKG
adb -s "$TV" shell cmd package set-home-activity $PKG/.Home | grep -q Success ||
    echo "Ana Ekran tuşu TV'ye bırakılmış görünüyor. Geri almak için: Eftv > Ayarlar > Ana Ekran tuşu"

# TV'nin launcher'ı yüksek öncelikle kayıtlıysa üstteki komut "Success" der ama etkisi olmaz. Sonuca bak.
NOW=$(adb -s "$TV" shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tr -d '\r' | tail -n 1)
case "$NOW" in
    $PKG/*) echo "Eftv varsayılan ana ekran oldu." ;;
    *)
        echo "TV kendi ana ekranında ısrar ediyor ($NOW). Ana ekran koruması açılıyor."
        CUR=$(adb -s "$TV" shell settings get secure enabled_accessibility_services | tr -d '\r')
        case "$CUR" in
            *"$SVC"*) ;;
            null|"") adb -s "$TV" shell settings put secure enabled_accessibility_services "$SVC" ;;
            *) adb -s "$TV" shell settings put secure enabled_accessibility_services "$CUR:$SVC" ;;
        esac
        adb -s "$TV" shell settings put secure accessibility_enabled 1
        ;;
esac
adb -s "$TV" shell am start -n $PKG/.HomeActivity
echo "Tamam. Kumandadan Ana Ekran tuşuna basıp deneyin."
