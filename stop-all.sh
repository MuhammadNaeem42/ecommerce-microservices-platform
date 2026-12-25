#!/usr/bin/env bash
# Stops and removes the containers. Database and image-upload volumes are kept; add -v to delete them too.
set -euo pipefail
cd "$(dirname "$0")"
docker compose down "$@"
