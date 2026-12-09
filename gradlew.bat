@echo off
REM Minimal Gradle bootstrap wrapper for Amir VPN (not the official wrapper script).
setlocal
set GRADLE_VERSION=8.7
if "%GRADLE_USER_HOME%"=="" set GRADLE_USER_HOME=%USERPROFILE%\.gradle
set DIST_DIR=%GRADLE_USER_HOME%\wrapper\dists\gradle-%GRADLE_VERSION%-bin
if not exist "%DIST_DIR%\gradle-%GRADLE_VERSION%\bin\gradle.bat" (
  echo Downloading Gradle %GRADLE_VERSION%...
  mkdir "%DIST_DIR%" 2>nul
  powershell -NoProfile -Command "Invoke-WebRequest -Uri 'https://services.gradle.org/distributions/gradle-%GRADLE_VERSION%-bin.zip' -OutFile \"$env:TEMP\gradle-%GRADLE_VERSION%.zip\""
  powershell -NoProfile -Command "Expand-Archive -Force \"$env:TEMP\gradle-%GRADLE_VERSION%.zip\" -DestinationPath '%DIST_DIR%'"
)
"%DIST_DIR%\gradle-%GRADLE_VERSION%\bin\gradle.bat" %*
