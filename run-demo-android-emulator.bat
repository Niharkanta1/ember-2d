@echo off
setlocal EnableExtensions EnableDelayedExpansion

set "DEMO=%~1"
if not defined DEMO set "DEMO=demo-platformer"
if not "%~2"=="" goto usage
set "ANDROID_MODULE=%~dp0demos\%DEMO%\android\build.gradle"
if not exist "!ANDROID_MODULE!" (
    echo Unknown demo or Android launcher: "!DEMO!"
    goto usage
)

set "SDK=%ANDROID_SDK_ROOT%"
if not defined SDK set "SDK=%ANDROID_HOME%"
if not defined SDK set "SDK=%LOCALAPPDATA%\Android\Sdk"
if exist "!SDK!\platform-tools\adb.exe" set "PATH=!SDK!\platform-tools;!PATH!"
where adb.exe >nul 2>nul
if errorlevel 1 (
    echo adb was not found. Add Android SDK platform-tools to PATH or set ANDROID_SDK_ROOT.
    exit /b 1
)
set "ADB=adb"

call :findEmulator
if not defined SERIAL (
    if exist "!SDK!\emulator\emulator.exe" set "PATH=!SDK!\emulator;!PATH!"
    where emulator.exe >nul 2>nul
    if errorlevel 1 (
        echo emulator was not found. Install the Android Emulator or add it to PATH.
        exit /b 1
    )
    set "EMULATOR=emulator"
    for /f "delims=" %%A in ('emulator -list-avds 2^>nul ^| findstr /r /c:"^[A-Za-z0-9][A-Za-z0-9_.-]*$"') do if not defined AVD set "AVD=%%A"
    if not defined AVD (
        echo No Android Virtual Device is configured. Create one in Android Studio Device Manager.
        exit /b 1
    )
    echo Starting Android Virtual Device "!AVD!"...
    start "Ember2D Android Emulator" emulator -avd "!AVD!"
    for /l %%I in (1,1,120) do (
        call :findEmulator
        if defined SERIAL goto emulatorFound
        powershell -NoProfile -Command "Start-Sleep -Seconds 2" >nul
    )
    echo Timed out waiting for the Android emulator to connect to adb.
    exit /b 1
)

:emulatorFound
echo Waiting for emulator !SERIAL! to finish booting...
call :waitForBoot
if errorlevel 1 (
    echo Timed out waiting for emulator !SERIAL! to finish booting.
    exit /b 1
)

call :readApplicationId
if not defined APP_ID (
    echo Could not read applicationId from "!ANDROID_MODULE!".
    exit /b 1
)

pushd "%~dp0"
set "ANDROID_SERIAL=!SERIAL!"
call gradlew.bat ":demos:!DEMO!:android:installDebug"
if errorlevel 1 (
    popd
    echo Android build or installation failed.
    exit /b 1
)
popd

"!ADB!" -s "!SERIAL!" shell monkey -p "!APP_ID!" 1
if errorlevel 1 (
    echo The APK was installed, but Android could not launch "!APP_ID!".
    exit /b 1
)
exit /b 0

:findEmulator
set "SERIAL="
for /f "skip=1 tokens=1,2" %%A in ('adb devices 2^>nul') do (
    if /i "%%B"=="device" (
        echo %%A| findstr /b /c:"emulator-" >nul
        if not errorlevel 1 if not defined SERIAL set "SERIAL=%%A"
    )
)
exit /b 0

:waitForBoot
for /l %%I in (1,1,120) do (
    adb -s "!SERIAL!" shell getprop sys.boot_completed 2^>nul ^| findstr /x /c:"1" >nul
    if not errorlevel 1 goto waitBooted
    powershell -NoProfile -Command "Start-Sleep -Seconds 2" >nul
)
exit /b 1

:waitBooted
exit /b 0

:readApplicationId
set "APP_ID="
for /f "tokens=3 delims=' " %%A in ('findstr /c:"applicationId =" "!ANDROID_MODULE!"') do set "APP_ID=%%A"
exit /b 0

:usage
echo Usage: %~nx0 [demo-name]
echo Example: %~nx0 demo-platformer
echo Supported demos:
echo   demo-ai  demo-climate  demo-gold-in-shadows  demo-novel
echo   demo-physics-platformer  demo-platformer  demo-procgen
echo   demo-rpg  demo-shooter  demo-stress-lab
exit /b 2
