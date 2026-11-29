#!/bin/bash
set -e

cd "$(dirname "$(readlink -f "$0")")"

if [ ! -f .env ]; then
    cp .env.example .env
fi

docker compose --env-file .env \
    -f /infra/compose.server.database.yaml \
    up