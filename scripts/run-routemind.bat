@echo off
setlocal enabledelayedexpansion

REM ============================================================================
REM RouteMind Desktop Application Launcher (Windows)
REM ============================================================================

cd /d "%~dp0\.."

where java >nul 2>&1
if errorlevel 1 (
    echo [ERROR] Java 17+ was not found on PATH.
    echo Install JDK 17+ and ensure 'java' is available in your PATH.
    exit /b 1
)

if not exist "target\routemind.jar" (
    echo [ERROR] Runnable JAR not found at target\routemind.jar
    echo Build the project first with:
    echo     mvn clean package
    exit /b 1
)

if not exist "config\database.properties" (
    if not exist "src\main\resources\config\database.properties" (
        if "%ROUTEMIND_DB_URL%"=="" (
            echo [WARN] No config\database.properties found and ROUTEMIND_DB_URL is unset.
            echo        Copy config\application.properties.example to config\database.properties
            echo        and configure your local MySQL 8 credentials before loading live GTFS data.
        )
    )
)

echo Launching RouteMind Chennai Multimodal Journey Planner (-Xmx2g)...
java -Xmx2g -jar "target\routemind.jar" %*
endlocal
