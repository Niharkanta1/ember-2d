@echo off
setlocal

pushd "%~dp0"
if errorlevel 1 (
    echo Could not open the repository directory: "%~dp0"
    exit /b 1
)

if not exist "%~dp0gradlew.bat" (
    echo Gradle wrapper not found: "%~dp0gradlew.bat"
    popd
    exit /b 1
)

call "%~dp0gradlew.bat" ":tools:editor:run"
set "RESULT=%ERRORLEVEL%"
popd
exit /b %RESULT%
