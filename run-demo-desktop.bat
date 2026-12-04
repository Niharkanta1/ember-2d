@echo off
setlocal

set "DEMO=%~1"
if not defined DEMO set "DEMO=demo-platformer"

if not "%~2"=="" goto usage
if not exist "%~dp0demos\%DEMO%\desktop\build.gradle" (
    echo Unknown demo or desktop launcher: "%DEMO%"
    goto usage
)

pushd "%~dp0"
call gradlew.bat ":demos:%DEMO%:desktop:run"
set "RESULT=%ERRORLEVEL%"
popd
exit /b %RESULT%

:usage
echo Usage: %~nx0 [demo-name]
echo Example: %~nx0 demo-platformer
echo Supported demos:
echo   demo-ai  demo-climate  demo-gold-in-shadows  demo-novel
echo   demo-physics-platformer  demo-platformer  demo-procgen
echo   demo-rpg  demo-shooter  demo-stress-lab
exit /b 2
