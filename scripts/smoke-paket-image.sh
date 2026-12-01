#!/usr/bin/env bash
# Smoke-Test: Beispielpaket-Image (FROM Basis) startet gegen die Dummy-App und wird healthy.
# Aufruf: scripts/smoke-paket-image.sh [basis-image]   (ohne Argument wird die Basis aus dem Repo gebaut)
set -euo pipefail
cd "$(dirname "$0")/.."

BASIS="${1:-}"
if [ -z "$BASIS" ]; then
  BASIS="basis:smoke-$$"
  gebaut=1
  docker build -t "$BASIS" .
fi
PAKET="paket-smoke:$$"
docker build --build-arg "BASIS_IMAGE=$BASIS" -t "$PAKET" example-package

work="$(mktemp -d)"
dummy_pid=""
container=""
cleanup() {
  [ -n "$container" ] && docker kill "$container" >/dev/null 2>&1 || true
  [ -n "$dummy_pid" ] && kill "$dummy_pid" 2>/dev/null || true
  rm -rf "$work"
  docker rmi "$PAKET" >/dev/null 2>&1 || true
  [ -n "${gebaut:-}" ] && docker rmi "$BASIS" >/dev/null 2>&1 || true
}
trap cleanup EXIT

# Dummy-App auf zufälligem Port (der IdP wird erst beim Login gebraucht, nicht beim Start)
port="$(node -e "const s=require('net').createServer().listen(0,()=>{console.log(s.address().port);s.close()})")"
DUMMY_ISSUER_URL=http://host.docker.internal:1/realms/dummy PORT="$port" node dummy-app/server.mjs > "$work/dummy.log" &
dummy_pid=$!
for _ in $(seq 50); do [ -s "$work/dummy.log" ] && break; sleep 0.2; done
[ -s "$work/dummy.log" ] || { echo "Dummy-App startet nicht" >&2; exit 1; }

mkdir -p "$work/config" "$work/secrets" "$work/data"
cat > "$work/config/config.yaml" <<YAML
appUrl: http://host.docker.internal:$port
idpUrl: http://host.docker.internal:1/realms/dummy
allowlist:
  - http://host.docker.internal:$port
  - http://host.docker.internal:1/realms/dummy
basicAuth:
  benutzerRef: secret:basis-benutzer
  passwortRef: secret:basis-passwort
YAML
printf 'tester' > "$work/secrets/basis-benutzer"
printf 'geheim' > "$work/secrets/basis-passwort"
chmod -R a+rwX "$work"

container="$(docker run -d --rm -p 127.0.0.1::8080 --add-host host.docker.internal:host-gateway \
  -v "$work/config:/config:ro" -v "$work/secrets:/run/secrets:ro" -v "$work/data:/data" "$PAKET")"

for _ in $(seq 90); do
  status="$(docker inspect -f '{{.State.Health.Status}}' "$container" 2>/dev/null || echo gone)"
  [ "$status" = healthy ] && break
  [ "$status" = gone ] && break
  [ "$status" = unhealthy ] && break
  sleep 2
done
if [ "$status" != healthy ]; then
  echo "Container nicht healthy ($status)" >&2
  docker logs "$container" 2>&1 | tail -30 >&2 || true
  exit 1
fi

hostport="$(docker port "$container" 8080/tcp | head -1)"
code="$(node -e "fetch('http://$hostport/api/szenarien',{headers:{authorization:'Basic '+Buffer.from('tester:geheim').toString('base64')}}).then(r=>console.log(r.status))")"
[ "$code" = 200 ] || { echo "GET /api/szenarien liefert $code" >&2; exit 1; }
echo "OK: Paket-Image healthy, API antwortet (Basis $BASIS)"
