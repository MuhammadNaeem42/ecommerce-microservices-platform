#!/usr/bin/env bash
# Builds and starts MySQL, Redis, MongoDB, all Spring Boot services and the React client.
set -euo pipefail
cd "$(dirname "$0")"

if [ ! -f .env ]; then
  echo "Missing .env - copy .env.example to .env and fill in the values first." >&2
  exit 1
fi

export COMPOSE_HTTP_TIMEOUT=300
docker compose up --build "$@"
