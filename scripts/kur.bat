@echo off
chcp 65001 >nul
rem Eftv'yi TV'ye kurar ve ana ekran yapar.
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
set SVC=%PKG%/%PKG%.HomeGuardService

adb connect %TV%
echo TV ekraninda izin penceresi cikarsa onaylayin.
adb -s %TV% wait-for-device
adb -s %TV% install -r "%APK%" || exit /b 1

rem "Senin icin" satiri icin izin. Desteklemeyen TV'de sessizce gecilir.
adb -s %TV% shell pm grant %PKG% android.permission.READ_TV_LISTINGS >nul 2>&1

echo Makine koduna derleniyor, birkac dakika surebilir...
adb -s %TV% shell cmd package compile -m speed -f %PKG%
adb -s %TV% shell cmd package set-home-activity %PKG%/.Home | findstr Success >nul || echo Ana Ekran tusu TV'ye birakilmis gorunuyor. Geri almak icin: Eftv, Ayarlar, Ana Ekran tusu

rem TV'nin launcher'i oncelikliyse ustteki komut "Success" der ama etkisi olmaz. Sonuca bak.
adb -s %TV% shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | findstr /b /c:"%PKG%/" >nul
if not errorlevel 1 goto done

echo TV kendi ana ekraninda israr ediyor. Ana ekran korumasi aciliyor.
set CUR=
for /f "delims=" %%S in ('adb -s %TV% shell settings get secure enabled_accessibility_services') do set "CUR=%%S"
if "%CUR%"=="null" set CUR=
echo "%CUR%" | findstr /c:"%SVC%" >nul
if not errorlevel 1 goto enable
if "%CUR%"=="" (set "NEW=%SVC%") else (set "NEW=%CUR%:%SVC%")
adb -s %TV% shell settings put secure enabled_accessibility_services %NEW%
:enable
adb -s %TV% shell settings put secure accessibility_enabled 1

:done
adb -s %TV% shell am start -n %PKG%/.HomeActivity
echo Tamam. Kumandadan Ana Ekran tusuna basip deneyin.
