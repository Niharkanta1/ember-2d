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

set "SERIAL="
for /f "delims=" %%A in ('adb -d get-serialno 2^>nul') do set "SERIAL=%%A"
if not defined SERIAL (
    echo No USB-connected Android phone found. Connect and authorize one phone with USB debugging enabled.
    echo If multiple USB devices are connected, disconnect all but the phone to deploy.
    exit /b 1
)
if /i "!SERIAL!"=="unknown" (
    echo No USB-connected Android phone found. Connect and authorize one phone with USB debugging enabled.
    exit /b 1
)
set "STATE="
for /f "delims=" %%A in ('adb -s "!SERIAL!" get-state 2^>nul') do set "STATE=%%A"
if /i not "!STATE!"=="device" (
    echo Phone "!SERIAL!" is not authorized or ready. Check its screen and approve USB debugging.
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
