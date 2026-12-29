#!/usr/bin/env bash
# A fresh Matrix, Paperless and Radicale for SignInTest, at the versions a real home runs. Prints "ready" once all take sign-ins.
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

mkdir "$DIR/radicale"
echo "ada:dav-pass" > "$DIR/radicale/users"
printf '[server]\nhosts = 0.0.0.0:5232\n[auth]\ntype = htpasswd\nhtpasswd_filename = /etc/radicale/users\nhtpasswd_encryption = plain\n[rights]\ntype = owner_only\n[storage]\nfilesystem_folder = /tmp/collections\n' > "$DIR/radicale/config"
chmod -R a+rX "$DIR/radicale"
docker run -d --rm --network "$NET" -p 127.0.0.1:8032:5232 -v "$DIR/radicale:/etc/radicale:ro" "$(image ghcr.io/kozea/radicale)" --config /etc/radicale/config > /dev/null

until curl -fsS -o /dev/null http://127.0.0.1:8018/_matrix/client/versions 2> /dev/null; do sleep 1; done
docker exec "$MATRIX" register_new_matrix_user -u ada -p ada-pass --no-admin -c /config/homeserver.yaml http://127.0.0.1:8008 > /dev/null
until curl -fsS -o /dev/null http://127.0.0.1:8010/accounts/login/ 2> /dev/null; do sleep 1; done
docker exec -u paperless "$PAPERLESS" python3 manage.py shell -v 0 -c "
from django.contrib.auth.models import User
from rest_framework.authtoken.models import Token
Token.objects.create(user=User.objects.create_superuser('ada', password='ada-pass'), key='0123456789abcdef0123456789abcdef01234567')"
# The calendar and address book as the home makes them (radicale-account.sh), with an appointment and a contact in them
dav() { curl -fsS -o /dev/null -u ada:dav-pass "$@"; }
until dav http://127.0.0.1:8032/.web/ 2> /dev/null; do sleep 1; done
for c in "calendar calendar caldav" "contacts addressbook carddav"; do
	read -r name type space <<< "$c"
	dav -X MKCOL "http://127.0.0.1:8032/ada/$name/" --data "<mkcol xmlns=\"DAV:\"><set><prop><resourcetype><collection/><$type xmlns=\"urn:ietf:params:xml:ns:$space\"/></resourcetype><displayname>${name^}</displayname></prop></set></mkcol>"
done
printf 'BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:t\r\nBEGIN:VEVENT\r\nUID:dentist\r\nDTSTAMP:20260101T000000Z\r\nDTSTART:%sT090000Z\r\nSUMMARY:Dentist\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n' "$(date -d tomorrow +%Y%m%d)" \
	| dav -X PUT -H "Content-Type: text/calendar" --data-binary @- http://127.0.0.1:8032/ada/calendar/dentist.ics
printf 'BEGIN:VCARD\r\nVERSION:3.0\r\nUID:bob\r\nN:Baker;Bob;;;\r\nFN:Bob Baker\r\nEND:VCARD\r\n' \
	| dav -X PUT -H "Content-Type: text/vcard" --data-binary @- http://127.0.0.1:8032/ada/contacts/bob.vcf
echo ready
sleep infinity
