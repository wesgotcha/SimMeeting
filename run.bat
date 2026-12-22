@echo off
setlocal EnableExtensions EnableDelayedExpansion
chcp 65001 >nul
cd /d "%~dp0"
title SimMeeting

set "SIM_JAVA="
if defined JAVA_HOME call :try "%JAVA_HOME%\bin\java.exe"
call :scanRoot "%ProgramFiles%\Eclipse Adoptium"
call :scanRoot "%ProgramFiles%\Java"
call :scanRoot "%ProgramFiles%\Microsoft"
call :scanRoot "%ProgramFiles%\Zulu"
call :scanRoot "%ProgramFiles%\BellSoft"
call :scanRoot "%ProgramFiles%\JetBrains"
call :scanRoot "%USERPROFILE%\.jdks"
call :scanRoot "%USERPROFILE%\.gradle\jdks"
call :scanRoot "%LOCALAPPDATA%\Programs\Eclipse Adoptium"
call :scanRoot "D:\Program Files\Eclipse Adoptium"
call :scanRoot "D:\Program Files\Java"
call :scanRoot "D:\Java"
for /d %%D in ("D:\IntelliJ IDEA*") do call :try "%%~D\jbr\bin\java.exe"
for /d %%D in ("%LOCALAPPDATA%\Programs\IntelliJ IDEA*") do call :try "%%~D\jbr\bin\java.exe"
call :try "%ProgramFiles%\Android\Android Studio\jbr\bin\java.exe"
if not defined SIM_JAVA call :try "java"

if not defined SIM_JAVA (
  echo.
  echo [SimMeeting] Java 17 or newer was not found.
  echo Please install JDK 17 ^(for example Eclipse Temurin 17^), then run run.bat again.
  echo Download: https://adoptium.net/temurin/releases/?version=17
  echo.
  pause
  exit /b 1
)

if /i "%~1"=="--check" (
  echo [SimMeeting] Java selected: !SIM_JAVA!
  "!SIM_JAVA!" -version
  exit /b 0
)

if not exist "release\SimMeeting.jar" (
  echo [SimMeeting] release\SimMeeting.jar not found, trying to build with Maven...
  where mvn >nul 2>nul
  if errorlevel 1 (
    echo Maven was not found. Please run build.bat first or install Maven.
    pause
    exit /b 1
  )
  call mvn -q -DskipTests package
  if errorlevel 1 (
    echo Maven build failed. Please check the messages above.
    pause
    exit /b 1
  )
  if not exist "release" mkdir "release"
  copy /Y "target\SimMeeting.jar" "release\SimMeeting.jar" >nul
)

"!SIM_JAVA!" -Dfile.encoding=UTF-8 -Dsimmeeting.home=%~dp0. -jar "release\SimMeeting.jar"
if errorlevel 1 (
  echo.
  echo [SimMeeting] The program exited with an error. Check the messages above and make sure the data folder and config.properties are writable.
  pause
)
endlocal
exit /b 0

:scanRoot
if defined SIM_JAVA exit /b
if "%~1"=="" exit /b
if not exist "%~1" exit /b
for /d %%D in ("%~1\*") do (
  if exist "%%~D\bin\java.exe" call :try "%%~D\bin\java.exe"
  if exist "%%~D\jbr\bin\java.exe" call :try "%%~D\jbr\bin\java.exe"
)
exit /b

:try
if defined SIM_JAVA exit /b
if "%~1"=="" exit /b
if not exist "%~1" exit /b
set "VER="
for /f "tokens=3" %%v in ('"%~1" -version 2^>^&1') do if not defined VER set "VER=%%v"
if not defined VER exit /b
set "VER=!VER:"=!"
for /f "tokens=1 delims=." %%m in ("!VER!") do set "MAJOR=%%m"
if !MAJOR! GEQ 17 set "SIM_JAVA=%~1"
exit /b
