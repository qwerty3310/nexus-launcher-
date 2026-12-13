@echo off
setlocal
set GRADLE_VERSION=9.6.0
if not defined GRADLE_USER_HOME set GRADLE_USER_HOME=%USERPROFILE%\.gradle
set BASE=%GRADLE_USER_HOME%\nexus-bootstrap
set DIST=%BASE%\gradle-%GRADLE_VERSION%
set EXE=%DIST%\bin\gradle.bat
set ZIP=%BASE%\gradle-%GRADLE_VERSION%-bin.zip
if not exist "%EXE%" (
  if not exist "%BASE%" mkdir "%BASE%"
  if not exist "%ZIP%" (
    powershell -NoProfile -ExecutionPolicy Bypass -Command "Invoke-WebRequest -Uri 'https://services.gradle.org/distributions/gradle-%GRADLE_VERSION%-bin.zip' -OutFile '%ZIP%'"
    if errorlevel 1 exit /b %errorlevel%
  )
  powershell -NoProfile -ExecutionPolicy Bypass -Command "Expand-Archive -LiteralPath '%ZIP%' -DestinationPath '%BASE%' -Force"
  if errorlevel 1 exit /b %errorlevel%
)
call "%EXE%" %*
exit /b %errorlevel%
