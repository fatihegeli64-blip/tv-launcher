#!/usr/bin/env sh
# Eftv'yi TV'ye kurar; istersen varsayılan ana ekran yapar.
# Kullanım: scripts/kur.sh <TV-IP> [apk]
set -eu
IP="${1:?Kullanım: scripts/kur.sh <TV-IP> [apk]}"
APK="${2:-app/build/outputs/apk/release/app-release.apk}"
PKG=tv.dalga.launcher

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
adb -s "$TV" shell cmd package compile -m speed -f $PKG </dev/null

# Varsayılan ana ekranı yalnızca sen istersen değiştirir. TV'nin ayarlarından da seçebilirsin.
printf "Eftv varsayılan ana ekran olsun mu? [e/H] "
read -r CEVAP || CEVAP=h
case "$CEVAP" in
    e|E|evet|EVET)
        adb -s "$TV" shell cmd package set-home-activity $PKG/.Home || true
        # Bazı TV'ler "Success" der ama seçimi uygulamaz. Sonuca bak.
        NOW=$(adb -s "$TV" shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tr -d '\r' | tail -n 1)
        case "$NOW" in
            $PKG/*) echo "Eftv varsayılan ana ekran oldu." ;;
            *) echo "TV bu seçimi uygulamadı; Ana Ekran tuşu hâlâ şunu açıyor: $NOW"
               echo "Eftv > Ayarlar > \"HOME tuşu Eftv'yi açsın\" yolunu dene; izni README'de." ;;
        esac ;;
    *) echo "Varsayılan ana ekran değiştirilmedi. Eftv > Ayarlar > Varsayılan ana ekran bölümünden seçebilirsin." ;;
esac
adb -s "$TV" shell am start -n $PKG/.HomeActivity
echo "Tamam."
