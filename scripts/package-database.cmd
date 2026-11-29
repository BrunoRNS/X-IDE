@echo off
setlocal

cd /d "%~dp0"

if not exist .env (
    copy .env.example .env
)

docker compose --env-file .env -f infra\compose.server.database.yaml up

pausea
