#!/usr/bin/env bash
# Local development only: port-forwards for poking around the local portal (k3d) from the host, in the background.
# The apps themselves need no forward: Traefik answers on http://<app>.localhost:9000 (rwx, skills, pinmap, apps).
#
#   scripts/local/ports.sh start [target ...]     start the forwards (default: grafana metrics logs)
#   scripts/local/ports.sh stop  [target ...]     stop them (default: all that this script started)
#   scripts/local/ports.sh status                 what runs, what answers, which URLs
#
# Targets and what they open:
#   grafana    http://127.0.0.1:3000    Grafana (user admin, password admin: local only, see envs/local/grafana.yaml)
#   metrics    http://127.0.0.1:8428    VictoriaMetrics (vmui at /vmui, PromQL API)
#   logs       http://127.0.0.1:9428    VictoriaLogs (UI at /select/vmui)
#   postgres   127.0.0.1:5432           the shared CloudNativePG cluster (credentials: scripts/local/db-forward.sh <app> prints them;
#                                       do not run both at once, they use the same port). Not started by default.
#
# A forward reconnects by itself when its pod restarts. PID files and logs live in scripts/local/.run/ (git-ignored). A port that is
# already taken by something else (for example a forward you started by hand) is left alone and reported.
set -euo pipefail

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
run="$here/.run"
mkdir -p "$run"

# target: namespace service local-port service-port
spec() {
  case "$1" in
    grafana)  echo "monitoring grafana 3000 80" ;;
    metrics)  echo "monitoring victoria-metrics 8428 8428" ;;
    logs)     echo "monitoring victoria-logs 9428 9428" ;;
    postgres) echo "persistence postgres-rw 5432 5432" ;;
    *) echo "unknown target: $1 (grafana, metrics, logs, postgres)" >&2; return 1 ;;
  esac
}
url() {
  case "$1" in
    grafana)  echo "http://127.0.0.1:3000" ;;
    metrics)  echo "http://127.0.0.1:8428/vmui" ;;
    logs)     echo "http://127.0.0.1:9428/select/vmui" ;;
    postgres) echo "127.0.0.1:5432" ;;
  esac
}
listening() { lsof -nP -iTCP:"$1" -sTCP:LISTEN >/dev/null 2>&1; }
alive() { [[ -f "$run/$1.pid" ]] && kill -0 "$(cat "$run/$1.pid")" 2>/dev/null; }

start_one() {
  local t=$1 ns svc lport sport
  read -r ns svc lport sport < <(spec "$t")
  if alive "$t"; then echo "$t: already running ($(url "$t"))"; return; fi
  if listening "$lport"; then echo "$t: port $lport is taken by another process, left alone ($(url "$t"))"; return; fi
  (
    trap 'exit 0' TERM INT
    while true; do
      kubectl -n "$ns" port-forward --address 127.0.0.1 "svc/$svc" "$lport:$sport" || true
      sleep 2
    done
  ) >"$run/$t.log" 2>&1 &
  echo $! >"$run/$t.pid"
  for _ in 1 2 3 4 5 6 7 8 9 10; do listening "$lport" && break; sleep 1; done
  if listening "$lport"; then echo "$t: $(url "$t")"; else echo "$t: started, not answering yet (see $run/$t.log)"; fi
}

stop_one() {
  local t=$1
  if alive "$t"; then
    pkill -P "$(cat "$run/$t.pid")" 2>/dev/null || true
    kill "$(cat "$run/$t.pid")" 2>/dev/null || true
    echo "$t: stopped"
  else
    echo "$t: not running (started by this script)"
  fi
  rm -f "$run/$t.pid"
}

status_one() {
  local t=$1 ns svc lport sport state
  read -r ns svc lport sport < <(spec "$t")
  if alive "$t"; then state="running (pid $(cat "$run/$t.pid"))"
  elif listening "$lport"; then state="port $lport in use by another process"
  else state="stopped"; fi
  printf '%-9s %-38s %s\n' "$t" "$state" "$(url "$t")"
}

cmd=${1:-status}; shift || true
case "$cmd" in
  start)  targets=("${@:-grafana metrics logs}"); [[ $# -gt 0 ]] || targets=(grafana metrics logs)
          for t in "${targets[@]}"; do spec "$t" >/dev/null; start_one "$t"; done ;;
  stop)   targets=("$@"); [[ $# -gt 0 ]] || targets=(grafana metrics logs postgres)
          for t in "${targets[@]}"; do spec "$t" >/dev/null; stop_one "$t"; done ;;
  status) for t in grafana metrics logs postgres; do status_one "$t"; done
          echo "apps (Traefik): http://rwx.localhost:9000  http://skills.localhost:9000  http://pinmap.localhost:9000  http://apps.localhost:9000/apps.json" ;;
  *) echo "usage: $0 start|stop|status [grafana|metrics|logs|postgres ...]" >&2; exit 2 ;;
esac
