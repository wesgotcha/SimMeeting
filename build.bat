@echo off
setlocal EnableExtensions EnableDelayedExpansion
chcp 65001 >nul
cd /d "%~dp0"

set "SIM_JAVA="
if defined JAVA_HOME call :try "%JAVA_HOME%\bin\java.exe"
call :scanRoot "%ProgramFiles%\Eclipse Adoptium"
call :scanRoot "%ProgramFiles%\Java"
call :scanRoot "%ProgramFiles%\Microsoft"
call :scanRoot "%ProgramFiles%\Zulu"
call :scanRoot "%ProgramFiles%\JetBrains"
call :scanRoot "%USERPROFILE%\.jdks"
call :scanRoot "%LOCALAPPDATA%\Programs\Eclipse Adoptium"
call :scanRoot "D:\Program Files\Eclipse Adoptium"
call :scanRoot "D:\Java"
for /d %%D in ("D:\IntelliJ IDEA*") do call :try "%%~D\jbr\bin\java.exe"
if not defined SIM_JAVA call :try "java"

if not defined SIM_JAVA (
  echo Java 17 or newer was not found. Please install JDK 17 first.
  pause
  exit /b 1
)

for %%P in ("!SIM_JAVA!\..\..") do set "JAVA_HOME=%%~fP"
echo Using Java: !SIM_JAVA!
where mvn >nul 2>nul
if errorlevel 1 (
  echo Maven was not found. Please install Maven 3.9+ and add it to PATH.
  pause
  exit /b 1
)

call mvn clean package
if errorlevel 1 (
  echo Build or tests failed. Please check the messages above.
  pause
  exit /b 1
)
if not exist "release" mkdir "release"
copy /Y "target\SimMeeting.jar" "release\SimMeeting.jar" >nul
echo.
echo Build finished: release\SimMeeting.jar
echo Double-click run.bat to start SimMeeting.
pause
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
