#!/usr/bin/env bash
# A fresh home for PushDeliveryTest: homecloud's sign-up service, and ntfy with the same access rules as a real home.
# Needs docker, uv and ../homecloud. Runs until Ctrl-C, and forgets everything then: start it again for each test run.
set -euo pipefail
cd "$(dirname "$0")"

IMAGE=binwiederhier/ntfy:$(sed -n '/binwiederhier\/ntfy/,/}/ s/.*finalImageTag = "\(.*\)";/\1/p' ../homecloud/cfg.nix)
DIR=$(mktemp -d)
NTFY=$(docker run -d --rm -p 127.0.0.1:2599:80 -e NTFY_BASE_URL=http://10.0.2.2:2599 \
	-e NTFY_AUTH_FILE=/tmp/auth.db -e NTFY_CACHE_FILE=/tmp/cache.db -e NTFY_AUTH_DEFAULT_ACCESS=deny-all "$IMAGE" serve)
trap 'docker stop -t 2 "$NTFY" > /dev/null; rm -rf "$DIR"' EXIT

until curl -fsS -o /dev/null http://127.0.0.1:2599/v1/health 2> /dev/null; do sleep 0.5; done
docker exec -e NTFY_PASSWORD=right-password "$NTFY" ntfy user add phone
docker exec "$NTFY" ntfy access phone 'up*' ro
docker exec "$NTFY" ntfy access everyone 'up*' wo

cat > "$DIR/settings.json" <<'JSON'
{"token": "test-token-test-token-test-token", "sign_ins": {"ntfy": {"ntfy_url": "http://10.0.2.2:2599", "ntfy_user": "phone", "ntfy_password": "right-password"}}}
JSON
uv run --no-project --with fastapi --with uvicorn python ../homecloud/signup/signup.py "$DIR/settings.json" "$DIR/signup.db" 2598
