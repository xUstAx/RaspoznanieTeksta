@echo off
rem ============================================================
rem  Run the application (double-click). Builds first if needed.
rem ============================================================
setlocal EnableExtensions
cd /d "%~dp0"

rem ---- locate java.exe: JAVA_HOME, .jdks, Program Files, PATH ----
set "JAVAEXE="
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVAEXE=%JAVA_HOME%\bin\java.exe"
if not defined JAVAEXE for /d %%D in ("%USERPROFILE%\.jdks\*") do (
    if exist "%%D\bin\java.exe" if not defined JAVAEXE set "JAVAEXE=%%D\bin\java.exe"
)
if not defined JAVAEXE for /d %%D in ("C:\Program Files\Java\*") do (
    if exist "%%D\bin\java.exe" if not defined JAVAEXE set "JAVAEXE=%%D\bin\java.exe"
)
if not defined JAVAEXE (
    where java >nul 2>nul && set "JAVAEXE=java"
)
if not defined JAVAEXE (
    echo [ERROR] Java not found. Install JDK 17+ or open the project in IntelliJ IDEA.
    pause
    exit /b 1
)
echo Using: "%JAVAEXE%"

rem ---- build if needed ----
if not exist "target\classes\raspoznanieteksta\Main.class" (
    echo First build...
    call "%~dp0Build.bat"
)
if not exist "target\cp.txt" call "%~dp0Build.bat"
if not exist "target\classes\raspoznanieteksta\Main.class" (
    echo [ERROR] Build failed - see messages above.
    pause
    exit /b 1
)

rem ---- run ----
set /p CP=<"target\cp.txt"
start "" "%JAVAEXE%" -Dorg.slf4j.simpleLogger.defaultLogLevel=off -cp "target\classes;%CP%" raspoznanieteksta.Main
