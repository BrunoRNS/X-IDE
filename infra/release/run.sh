#!/bin/sh
# Pull the required images from the registry and start the stack.
set -eu

cd "$(dirname "$0")"

if ! command -v docker >/dev/null 2>&1; then
    echo "Docker is required: https://docs.docker.com/get-docker/" >&2
    exit 1
fi

# The compose files join this shared network; create it on first run.
docker network inspect xide-network >/dev/null 2>&1 || docker network create xide-network

if [ ! -f .env ]; then
    cp .env.example .env
    echo "Created .env from .env.example; edit the database passwords before first use."
fi

# Pull every image referenced by the compose file (no-op if already present).
docker compose --env-file .env pull

# Start the stack. For the AI bundle, make sure the configured model is present.
docker compose --env-file .env up -d

if [ "${XIDE_PULL_MODEL:-1}" = "1" ] && docker compose --env-file .env ps --status running server-ai >/dev/null 2>&1; then
    model="${MODEL_NAME:-qwen2.5-coder:3b}"
    echo "Pulling Ollama model: $model"
    docker compose --env-file .env exec -T server-ai ollama pull "$model" || \
        echo "Warning: could not pull $model; the API will still start without it." >&2
fi

docker compose --env-file .env logs -f