@echo off
chcp 65001 >nul
rem Eftv'yi TV'ye kurar; istersen varsayilan ana ekran yapar.
rem Kullanim: scripts\kur.bat TV-IP [apk]
setlocal
if "%~1"=="" (
  echo Kullanim: scripts\kur.bat TV-IP [apk]
  exit /b 1
)
set TV=%~1:5555
set APK=%~2
if "%APK%"=="" set APK=app\build\outputs\apk\release\app-release.apk
set PKG=tv.dalga.launcher

adb connect %TV%
echo TV ekraninda izin penceresi cikarsa onaylayin.
adb -s %TV% wait-for-device
adb -s %TV% install -r "%APK%" || exit /b 1

rem "Senin icin" satiri icin izin. Desteklemeyen TV'de sessizce gecilir.
adb -s %TV% shell pm grant %PKG% android.permission.READ_TV_LISTINGS >nul 2>&1

echo Makine koduna derleniyor, birkac dakika surebilir...
adb -s %TV% shell cmd package compile -m speed -f %PKG%

rem Varsayilan ana ekrani yalnizca sen istersen degistirir. TV'nin ayarlarindan da secebilirsin.
set CEVAP=h
set /p CEVAP="Eftv varsayilan ana ekran olsun mu? [e/H] "
if /i not "%CEVAP%"=="e" (
  echo Varsayilan ana ekran degistirilmedi. Eftv, Ayarlar, Varsayilan ana ekran bolumunden secebilirsin.
  goto done
)
adb -s %TV% shell cmd package set-home-activity %PKG%/.Home
rem Bazi TV'ler "Success" der ama secimi uygulamaz. Sonuca bak.
adb -s %TV% shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | findstr /b /c:"%PKG%/" >nul
if errorlevel 1 (echo TV bu secimi uygulamadi, Ana Ekran tusu hala kendi arayuzunu aciyor.) else (echo Eftv varsayilan ana ekran oldu.)

:done
adb -s %TV% shell am start -n %PKG%/.HomeActivity
echo Tamam.
