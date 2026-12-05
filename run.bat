@echo off
setlocal EnableExtensions
cd /d "%~dp0"

set "ROOT=%CD%"
if not defined PORT set "PORT=8080"
set "TMP=%ROOT%\.tmp"
set "TEMP=%TMP%"
set "SQLITE_TMP=%TMP%\sqlite"

rem If the project has local tools, use them. Otherwise use global java/mvn from PATH.
if exist "%ROOT%\.tools\jdk-17.0.21+9\bin\java.exe" (
    set "JAVA_HOME=%ROOT%\.tools\jdk-17.0.21+9"
    set "PATH=%ROOT%\.tools\jdk-17.0.21+9\bin;%PATH%"
)

if exist "%ROOT%\.tools\apache-maven-3.9.9\bin\mvn.cmd" (
    set "MVN=%ROOT%\.tools\apache-maven-3.9.9\bin\mvn.cmd"
    set "MAVEN_OPTS=-Dmaven.repo.local=%ROOT%\.tools\m2repo -Djava.io.tmpdir=%TMP%"
) else (
    set "MVN=mvn"
    set "MAVEN_OPTS=-Djava.io.tmpdir=%TMP%"
)

if not exist "%TMP%" mkdir "%TMP%" >nul 2>&1
if not exist "%SQLITE_TMP%" mkdir "%SQLITE_TMP%" >nul 2>&1

where java >nul 2>&1
if errorlevel 1 (
    echo.
    echo ERROR: Java not found.
    echo Install JDK 17 and add it to PATH, or set JAVA_HOME.
    echo.
    pause
    exit /b 1
)

call "%MVN%" -version >nul 2>&1
if errorlevel 1 (
    echo.
    echo ERROR: Maven not found.
    echo Install Maven 3.9+ and add mvn to PATH.
    echo.
    pause
    exit /b 1
)

echo.
echo ============================================
echo   MedZapis - application start
echo ============================================
echo   Java:   java -version
echo   Maven:  %MVN%
echo   DB:     %ROOT%\data\app.db
echo.
echo   Open after start:
echo   http://localhost:%PORT%
echo.
echo   Stop: Ctrl+C
echo ============================================
echo.

if exist "%ROOT%\target\doctor-appointment-1.0.0.jar" del /f /q "%ROOT%\target\doctor-appointment-1.0.0.jar"
call "%MVN%" -q -DskipTests package
if errorlevel 1 (
    echo.
    echo ERROR: build failed.
    echo.
    pause
    exit /b 1
)

set "JAVA_TOOL_OPTIONS=-Djava.io.tmpdir=%TMP% -Dorg.sqlite.tmpdir=%SQLITE_TMP%"
java -jar "%ROOT%\target\doctor-appointment-1.0.0.jar"
set "EXIT_CODE=%ERRORLEVEL%"

if not "%EXIT_CODE%"=="0" (
    echo.
    echo ERROR: application exited with code %EXIT_CODE%.
    echo Check the messages above.
    echo.
    pause
)

endlocal & exit /b %EXIT_CODE%

