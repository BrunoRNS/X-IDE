@echo off
setlocal EnableExtensions

title X-IDE - Server

cd /d "%~dp0"

echo.
echo ==========================================
echo             X-IDE SERVER
echo ==========================================
echo.

REM ------------------------------------------
REM Configuration
REM ------------------------------------------

if not defined RUN_SERVER_BUILD set "RUN_SERVER_BUILD=1"

if not exist ".env" (
    if exist ".env.example" (
        copy /Y ".env.example" ".env" >nul
        echo [INFO] Created .env from .env.example
        echo [WARNING] Check the example database passwords.
    ) else (
        echo [ERROR] .env.example not found.
        exit /b 1
    )
)

set "COMPOSE=docker compose --env-file .env -f infra/compose.yaml"

REM ------------------------------------------
REM Check Docker
REM ------------------------------------------

docker info >nul 2>&1

if errorlevel 1 (
    echo [ERROR] Docker is not running.
    exit /b 1
)

REM ------------------------------------------
REM Detect LAN IP
REM ------------------------------------------

if not defined TLS_HOST (
    for /f "usebackq delims=" %%I in (`powershell -NoProfile -Command "(Find-NetRoute -RemoteIPAddress 1.1.1.1 | Select-Object -First 1).IPAddress"`) do (
        set "TLS_HOST=%%I"
    )

    if defined TLS_HOST (
        set "TLS_HOST_AUTO=1"
        echo [INFO] Detected LAN IP: %TLS_HOST%
    ) else (
        echo [WARNING] Could not detect LAN IP.
        set "TLS_HOST=localhost"
    )
)

REM ------------------------------------------
REM Ensure Docker network
REM ------------------------------------------

docker network inspect xide-network >nul 2>&1

if errorlevel 1 (
    echo [INFO] Creating Docker network...
    docker network create xide-network

    if errorlevel 1 exit /b 1
)

REM ------------------------------------------
REM Package server
REM ------------------------------------------

if "%RUN_SERVER_BUILD%"=="1" (
    echo.
    echo [INFO] Packaging server...

    call mvnw.cmd -B -ntp -pl server -am -DskipTests package

    if errorlevel 1 (
        echo [ERROR] Maven packaging failed.
        exit /b 1
    )
)

REM ------------------------------------------
REM Build Docker image
REM ------------------------------------------

if "%RUN_SERVER_BUILD%"=="1" (
    echo.
    echo [INFO] Building Docker image...

    %COMPOSE% build --no-cache full-server

    if errorlevel 1 (
        echo [ERROR] Docker image build failed.
        exit /b 1
    )
)

REM ------------------------------------------
REM Start server
REM ------------------------------------------

echo.
echo [INFO] Starting X-IDE server...
echo [INFO] TLS_HOST=%TLS_HOST%
echo.

if "%RUN_SERVER_BUILD%"=="0" (
    set "TLS_HOST=%TLS_HOST%"
    %COMPOSE% up --force-recreate --no-build full-server
) else (
    %COMPOSE% up --force-recreate full-server
)

exit /b %errorlevel%
