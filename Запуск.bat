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
    echo [ERROR] Java not found. Install JDK 25+ or open the project in IntelliJ IDEA.
    pause
    exit /b 1
)
echo Using: "%JAVAEXE%"

rem ---- build if needed (Сборка.bat quiet: без лишней паузы) ----
if not exist "target\classes\formulagen\Main.class" (
    echo First build...
    call "%~dp0Сборка.bat" quiet
)
if not exist "target\libs" call "%~dp0Сборка.bat" quiet
if not exist "target\classes\formulagen\Main.class" (
    echo [ERROR] Build failed - see messages above.
    pause
    exit /b 1
)

rem ---- run without a console window (classpath короткий: wildcard по папке libs) ----
set "JAVAW=%JAVAEXE:java.exe=javaw.exe%"
if "%JAVAEXE%"=="java" set "JAVAW=javaw"
if not exist "%JAVAW%" if not "%JAVAW%"=="javaw" set "JAVAW=%JAVAEXE%"
start "" "%JAVAW%" -Xmx2g -Dfile.encoding=UTF-8 -cp "target\classes;target\libs\*" formulagen.Main