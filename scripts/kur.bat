@echo off
chcp 65001 >nul
rem Dalga'yi TV'ye kurar ve ana ekran yapar.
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
adb -s %TV% shell cmd package compile -m speed -f %PKG%
adb -s %TV% shell cmd package set-home-activity %PKG%/.HomeActivity
adb -s %TV% shell am start -n %PKG%/.HomeActivity
echo Tamam. Kumandadan Ana Ekran tusuna basip deneyin.
