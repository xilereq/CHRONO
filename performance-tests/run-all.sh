#!/usr/bin/env bash
set -euo pipefail

export MSYS_NO_PATHCONV=1
export MSYS2_ARG_CONV_EXCL="*"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$PROJECT_ROOT"

RUN_NAME="${1:-$(date +%Y-%m-%d_%H-%M-%S)}"
OUT_DIR="performance-tests/results/$RUN_NAME"
mkdir -p "$OUT_DIR"

echo "=== [1/4] Wgrywanie seed.sql do bazy PostgreSQL ==="
docker compose exec -T postgres sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' < performance-tests/seed.sql

echo "=== [2/4] Uruchamianie zbierania docker stats w tle ==="
STATS_FILE="$OUT_DIR/docker-stats.csv"
echo "timestamp,container,cpu_perc,mem_usage,mem_perc" > "$STATS_FILE"

collect_stats() {
  while true; do
    TS="$(date +%H:%M:%S)"
    docker stats --no-stream --format "${TS},{{.Name}},{{.CPUPerc}},{{.MemUsage}},{{.MemPerc}}" \
      chrono-backend chrono-postgres chrono-gui 2>/dev/null >> "$STATS_FILE" || true
    sleep 2
  done
}

collect_stats &
STATS_PID=$!
trap 'kill $STATS_PID 2>/dev/null || true' EXIT

echo "=== [3/4] Uruchamianie scenariuszy K6 (wyniki -> $OUT_DIR) ==="
for script_path in performance-tests/k6/[0-9]*.js; do
  scenario_name="$(basename "$script_path" .js)"
  echo "---> Scenariusz: $scenario_name"
  docker compose --profile perf run --rm k6 run \
    --summary-export="results/$RUN_NAME/${scenario_name}.json" \
    "k6/${scenario_name}.js" || true
done

kill "$STATS_PID" 2>/dev/null || true
trap - EXIT

echo "=== [4/4] Generowanie raportu Markdown ==="
if python3 -c "import sys" >/dev/null 2>&1; then
  python3 performance-tests/report.py "$OUT_DIR"
elif python -c "import sys" >/dev/null 2>&1; then
  python performance-tests/report.py "$OUT_DIR"
else
  MSYS_NO_PATHCONV=1 docker run --rm \
    -v "$PROJECT_ROOT/performance-tests:/scripts" \
    -w /scripts \
    python:3.11-slim \
    python3 report.py "results/$RUN_NAME"
fi
