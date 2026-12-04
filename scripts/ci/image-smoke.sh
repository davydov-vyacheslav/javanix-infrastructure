#!/bin/sh
# Image smoke test of a portal app, shared by the apps (called by .github/workflows/app-ci.yml): run the built image
# against a throwaway Postgres with dummy IdP settings and check what the unit tests cannot see (AOT and jlink
# problems): the management server and its endpoints, the OIDC registration, the module list of the jlink runtime on a
# request path.
# Usage: SMOKE_APP=<app> scripts/ci/image-smoke.sh <image>   (needs docker and curl; ports are chosen by docker)
#   SMOKE_APP            required: the app name; it names the database, its user, the containers and the IdP client id
#   SMOKE_PROP_PREFIX    prefix of the IdP environment variables, default PORTAL (the shared libraries read
#                        portal.auth.idp.*, so PORTAL_AUTH_IDP_ISSUER and so on); an app that has not moved to the libraries
#                        yet passes its own, for example RWX
#   SMOKE_IDP_CLIENT_ID  default: the app name        SMOKE_DB  default: the app name
#   SMOKE_ISSUER         default http://idp.invalid   SMOKE_POSTGRES_IMAGE  default postgres:17-alpine (the platform's major)
# MANAGEMENT_SERVER_PORT=8081 is set as the chart does (extraPorts): AOT compiled the management chain in, but the port
# itself is a runtime value, and without it the app fails at startup ("'port' must not be null").
# Not covered: sign-in, data mutation, export and delete-account need a session from the real IdP; the k3d rehearsal
# exercises them.
set -eu
image=${1:?usage: SMOKE_APP=<app> image-smoke.sh <image>}
name=${SMOKE_APP:?set SMOKE_APP to the app name}
prefix=${SMOKE_PROP_PREFIX:-PORTAL}
client_id=${SMOKE_IDP_CLIENT_ID:-$name}
db=${SMOKE_DB:-$name}
issuer=${SMOKE_ISSUER:-http://idp.invalid}
postgres_image=${SMOKE_POSTGRES_IMAGE:-postgres:17-alpine}
suffix=$$
net=$name-smoke-$suffix
pg=$name-smoke-pg-$suffix
app=$name-smoke-app-$suffix

cleanup() {
  status=$?
  if [ "$status" -ne 0 ]; then
    echo "--- app log (last 80 lines) ---" >&2
    docker logs --tail 80 "$app" >&2 2>&1 || true
  fi
  docker rm -f "$app" "$pg" >/dev/null 2>&1 || true
  docker network rm "$net" >/dev/null 2>&1 || true
  exit "$status"
}
trap cleanup EXIT

fail() { echo "FAIL: $*" >&2; exit 1; }

docker network create "$net" >/dev/null
docker run -d --name "$pg" --network "$net" -e POSTGRES_DB="$db" -e POSTGRES_USER="$db" -e POSTGRES_PASSWORD=smoke \
  "$postgres_image" >/dev/null
i=0
until docker exec "$pg" pg_isready -U "$db" -d "$db" >/dev/null 2>&1; do
  i=$((i + 1)); [ "$i" -lt 60 ] || fail "postgres did not become ready"; sleep 1
done

docker run -d --name "$app" --network "$net" -p 127.0.0.1::8080 -p 127.0.0.1::8081 \
  -e SPRING_DATASOURCE_URL=jdbc:postgresql://"$pg":5432/"$db" \
  -e MANAGEMENT_SERVER_PORT=8081 \
  -e SPRING_DATASOURCE_USERNAME="$db" -e SPRING_DATASOURCE_PASSWORD=smoke \
  -e "${prefix}_AUTH_IDP_ISSUER=$issuer" -e "${prefix}_AUTH_IDP_CLIENT_ID=$client_id" -e "${prefix}_AUTH_IDP_CLIENT_SECRET=dummy" \
  "$image" >/dev/null

port() { docker port "$app" "$1/tcp" | head -n1 | sed 's/.*://'; }
web=http://127.0.0.1:$(port 8080)
mgmt=http://127.0.0.1:$(port 8081)

i=0
until [ "$(curl -s -o /dev/null -w '%{http_code}' "$mgmt/actuator/health/readiness" || true)" = 200 ]; do
  i=$((i + 1)); [ "$i" -lt 90 ] || fail "readiness did not reach 200 on 8081 in 90 s"
  [ "$(docker inspect -f '{{.State.Running}}' "$app")" = true ] || fail "the container exited"
  sleep 1
done

code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
expect() { # expect <code> <description> <curl args...>
  want=$1; what=$2; shift 2
  got=$(code "$@" || true)
  [ "$got" = "$want" ] || fail "$what: expected $want, got $got"
  echo "ok: $what ($got)"
}

curl -s "$mgmt/actuator/health/readiness" | grep -q '"status":"UP"' || fail "readiness body is not UP"
echo "ok: readiness UP on 8081"
expect 200 "liveness on 8081" "$mgmt/actuator/health/liveness"
expect 200 "/actuator/prometheus on 8081" "$mgmt/actuator/prometheus"
expect 404 "/actuator/health not on 8080" "$web/actuator/health"
expect 200 "GET /api/v1/info" "$web/api/v1/info"
expect 401 "GET /api/v1/me without a session" "$web/api/v1/me"
expect 200 "GET / serves the frontend" "$web/"

location=$(curl -s -o /dev/null -w '%{redirect_url}' "$web/oauth2/authorization/idp" || true)
case $location in
  "$issuer"/oauth2/authorize?*code_challenge_method=S256*) echo "ok: /oauth2/authorization/idp redirects to the issuer with PKCE" ;;
  *) fail "/oauth2/authorization/idp: unexpected redirect '$location'" ;;
esac
echo "image smoke passed"
