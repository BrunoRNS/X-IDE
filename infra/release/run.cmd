@echo off
setlocal enabledelayedexpansion
cd /d "%~dp0"

where docker >nul 2>nul
if errorlevel 1 (
    echo Docker is required: https://docs.docker.com/get-docker/ 1>&2
    exit /b 1
)

rem The compose files join this shared network; create it on first run.
docker network inspect xide-network >nul 2>nul || docker network create xide-network

if not exist ".env" (
    copy /Y ".env.example" ".env" >nul
    echo Created .env from .env.example; edit the database passwords before first use.
)

rem Pull every image referenced by the compose file (no-op if already present).
docker compose --env-file .env pull

rem Start the stack. For the AI bundle, make sure the configured model is present.
docker compose --env-file .env up -d

docker compose --env-file .env ps --status running server-ai >nul 2>nul
if not errorlevel 1 (
    if not defined MODEL_NAME set "MODEL_NAME=qwen2.5-coder:3b"
    echo Pulling Ollama model: !MODEL_NAME!
    docker compose --env-file .env exec -T server-ai ollama pull "!MODEL_NAME!" || echo Warning: could not pull !MODEL_NAME!; the API will still start without it. 1>&2
)

docker compose --env-file .env logs -f