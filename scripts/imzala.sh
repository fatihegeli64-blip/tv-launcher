#!/usr/bin/env sh
# Derlenen APK'yı Eftv'nin kalıcı anahtarıyla imzalar.
# Kullanım: EFTV_SIFRE=... scripts/imzala.sh <eftv-imza.p12> <cikti.apk> [girdi.apk]
#
# Anahtar dosyası ve şifre depoya konmaz. 1.6'ya kadarki sürümler geçici bir anahtarla ("eski") imzalıydı;
# imza/devir.bin Android'e yeni anahtarın ("eftv") onun yerine geçtiğini söyler. Böylece Android 9 ve üstünde yeni
# imzalı APK eskisinin üstüne kurulur. Daha eski Android'ler devri tanımadığı için orada eski anahtar geçerlidir.
set -eu
KS="${1:?Kullanım: EFTV_SIFRE=... scripts/imzala.sh <eftv-imza.p12> <cikti.apk> [girdi.apk]}"
OUT="${2:?Çıktı dosyasını yazın}"
IN="${3:-app/build/outputs/apk/release/app-release.apk}"
: "${EFTV_SIFRE:?EFTV_SIFRE ortam değişkeninde anahtarın şifresi olmalı}"
export EFTV_SIFRE
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:?ANDROID_HOME tanımlı değil}}"
SIGNER=$(ls -d "$SDK"/build-tools/*/apksigner | sort -V | tail -n 1)
"$SIGNER" sign --out "$OUT" \
    --lineage "$(dirname "$0")/../imza/devir.bin" --rotation-min-sdk-version 28 --v4-signing-enabled false \
    --ks "$KS" --ks-key-alias eski --ks-pass env:EFTV_SIFRE \
    --next-signer --ks "$KS" --ks-key-alias eftv --ks-pass env:EFTV_SIFRE \
    "$IN"
"$SIGNER" verify --verbose --print-certs "$OUT" | grep -E "^Verifies|v[23].* scheme|certificate (DN|SHA-256)"
