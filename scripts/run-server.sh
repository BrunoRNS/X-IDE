#!/usr/bin/env bash

set -Eeuo pipefail

cd "$(dirname "$(realpath "$0")")"

echo
echo "=========================================="
echo "              X-IDE SERVER"
echo "=========================================="
echo

# ------------------------------------------
# Configuration
# ------------------------------------------

RUN_SERVER_BUILD="${RUN_SERVER_BUILD:-1}"

COMPOSE=(
    docker compose
    --env-file .env
    -f infra/compose.yaml
)

# ------------------------------------------
# Configure environment
# ------------------------------------------

if [[ ! -f .env ]]; then
    if [[ -f .env.example ]]; then
        cp .env.example .env
        echo "[INFO] Created .env from .env.example"
        echo "[WARNING] Check the example database passwords."
    else
        echo "[ERROR] .env.example not found."
        exit 1
    fi
fi

# ------------------------------------------
# Check Docker
# ------------------------------------------

if ! docker info >/dev/null 2>&1; then
    echo "[ERROR] Docker is not running or permission was denied."
    exit 1
fi

# ------------------------------------------
# Detect LAN IP
# ------------------------------------------

TLS_HOST_AUTO="${TLS_HOST_AUTO:-}"

if [[ -z "${TLS_HOST:-}" ]]; then
    LAN_IP="$(
        ip -4 route get 1.1.1.1 2>/dev/null |
        sed -n 's/.*src \([0-9.]*\).*/\1/p' |
        head -n 1
    )"

    if [[ -z "$LAN_IP" ]]; then
        LAN_IP="$(hostname -I 2>/dev/null | awk '{print $1}')"
    fi

    if [[ -z "$LAN_IP" ]]; then
        LAN_IP="localhost"
        echo "[WARNING] Could not detect LAN IP."
    else
        TLS_HOST_AUTO=1
        echo "[INFO] Detected LAN IP: $LAN_IP"
    fi

    TLS_HOST="$LAN_IP"
fi

export TLS_HOST
export TLS_HOST_AUTO

# ------------------------------------------
# Ensure Docker network
# ------------------------------------------

if ! docker network inspect xide-network >/dev/null 2>&1; then
    echo "[INFO] Creating Docker network..."
    docker network create xide-network
fi

# ------------------------------------------
# Package server
# ------------------------------------------

if [[ "$RUN_SERVER_BUILD" == "1" ]]; then
    echo
    echo "[INFO] Packaging server..."

    ./mvnw -B -ntp -pl server -am -DskipTests package

    echo
    echo "[INFO] Building Docker image..."

    "${COMPOSE[@]}" build --no-cache full-server
fi

# ------------------------------------------
# Start server
# ------------------------------------------

echo
echo "[INFO] Starting X-IDE server..."
echo "[INFO] TLS_HOST=$TLS_HOST"
echo

if [[ "$RUN_SERVER_BUILD" == "0" ]]; then
    "${COMPOSE[@]}" up --force-recreate --no-build \
        ${COMPOSE_ARGS:-} full-server
else
    "${COMPOSE[@]}" up --force-recreate \
        ${COMPOSE_ARGS:-} full-server
fi
