#!/usr/bin/env bash
# A fresh Matrix and Paperless for SignInTest, at the versions a real home runs. Prints "ready" once both take sign-ins.
# Needs docker and ../homecloud. Runs until Ctrl-C, and forgets everything then.
set -euo pipefail
cd "$(dirname "$0")"

image() { echo "$1:$(sed -n "\\#$1#,/}/ s/.*finalImageTag = \"\\(.*\\)\";/\\1/p" ../homecloud/cfg.nix)"; }

DIR=$(mktemp -d)
NET=setup-test-apps-$$
docker network create "$NET" > /dev/null
trap 'docker ps -q --filter network="$NET" | xargs -r docker stop -t 2 > /dev/null; docker network rm "$NET" > /dev/null; rm -rf "$DIR"' EXIT

# Reason: the home's own module, or Element X asks the owner to manage keys
cp ../homecloud/server/refuse_encryption.py "$DIR/"
cat > "$DIR/homeserver.yaml" <<'YAML'
server_name: home.test
public_baseurl: http://10.0.2.2:8018/
report_stats: false
listeners: [{port: 8008, type: http, tls: false, bind_addresses: ["0.0.0.0"], resources: [{names: [client]}]}]
database: {name: sqlite3, args: {database: /tmp/homeserver.db}}
media_store_path: /tmp/media
signing_key_path: /tmp/signing.key
registration_shared_secret: throwaway
trusted_key_servers: []
modules: [{module: refuse_encryption.RefuseEncryption, config: {}}]
extra_well_known_client_content: {"io.element.e2ee": {"default": false, "force_disable": true}}
# Reason: Synapse takes 5 sign-ins, then one every few minutes; the tests need more
rc_login: {address: {per_second: 100, burst_count: 100}, account: {per_second: 100, burst_count: 100}}
YAML
# Reason: the home's own rules, or Element X asks the owner to confirm their identity
{
	echo ":80 {"
	sed -n "/virtualHosts.\"matrix\./,/^  '';/p" ../homecloud/server/synapse.nix | sed '1d;$d' \
		| sed 's/${noKeys}/{"errcode": "M_FORBIDDEN", "error": "off"}/; s/127.0.0.1:${toString cfg.port}/matrix:8008/'
	echo "}"
} > "$DIR/Caddyfile"
chmod -R a+rX "$DIR"

MATRIX=$(docker run -d --rm --network "$NET" --network-alias matrix -v "$DIR:/config:ro" -e PYTHONPATH=/config \
	--entrypoint sh "$(image ghcr.io/element-hq/synapse)" -c \
	'python -m synapse.app.homeserver -c /config/homeserver.yaml --generate-keys && exec python -m synapse.app.homeserver -c /config/homeserver.yaml')
docker run -d --rm --network "$NET" -p 127.0.0.1:8018:80 -v "$DIR/Caddyfile:/etc/caddy/Caddyfile:ro" caddy:2 > /dev/null
docker run -d --rm --network "$NET" --network-alias redis redis:7-alpine > /dev/null
PAPERLESS=$(docker run -d --rm --network "$NET" -p 127.0.0.1:8010:8000 -e PAPERLESS_REDIS=redis://redis:6379 \
	-e PAPERLESS_URL=http://10.0.2.2:8010 -e PAPERLESS_ALLOWED_HOSTS='*' -e PAPERLESS_SECRET_KEY=throwaway "$(image ghcr.io/paperless-ngx/paperless-ngx)")

until curl -fsS -o /dev/null http://127.0.0.1:8018/_matrix/client/versions 2> /dev/null; do sleep 1; done
docker exec "$MATRIX" register_new_matrix_user -u ada -p ada-pass --no-admin -c /config/homeserver.yaml http://127.0.0.1:8008 > /dev/null
until curl -fsS -o /dev/null http://127.0.0.1:8010/accounts/login/ 2> /dev/null; do sleep 1; done
docker exec -u paperless "$PAPERLESS" python3 manage.py shell -v 0 -c "
from django.contrib.auth.models import User
from rest_framework.authtoken.models import Token
Token.objects.create(user=User.objects.create_superuser('ada', password='ada-pass'), key='0123456789abcdef0123456789abcdef01234567')"
echo ready
sleep infinity
