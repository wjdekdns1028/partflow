#!/usr/bin/env bash
# 성능 측정(요구사항 8.2). 측정 전용 MySQL(Docker)과 부품다있소(jar)를 따로 띄워 compose의 데이터를 건드리지 않는다.
#
#   perf/run.sh bom        BOM 정전개: WITH RECURSIVE vs 메모리 트리 (품목 5만, 깊이 6)
#   perf/run.sh mrp        MRP 배치: chunk 100 / 500 / 1000 (품목 1만, 계획 1,000건)
#   perf/run.sh trace      LOT 정방향 추적: idx_lc_lot 있음 vs 없음 (lot_consumption 100만 행, 200 RPS)
#   perf/run.sh produce    차 생산: 비관적 락 vs 낙관적 락 (동시 50)
#   perf/run.sh all        전부
#
# 필요한 것: Docker, JDK 21, k6. 결과는 reports/perf/*.json (커밋하지 않는다).
set -euo pipefail
cd "$(dirname "$0")/.."

PORT=${PERF_APP_PORT:-18080}
DB_PORT=${PERF_DB_PORT:-13306}
DB_NAME=partflow-perf-mysql
OUT=reports/perf
BASE_URL="http://localhost:$PORT"
# 측정용 DB의 비밀번호는 실행할 때마다 새로 만든다(어디에도 저장하지 않는다).
DB_PASSWORD=$(openssl rand -hex 16)
APP_PID=""
mkdir -p "$OUT"

# 항상 지금 소스로 만든 jar로 잰다(예전 jar가 남아 있으면 바뀐 코드가 측정에 반영되지 않는다).
./gradlew -q :apps:partflow-api:bootJar :tools:datagen:bootJar

stop_app() {
  if [ -n "$APP_PID" ] && kill -0 "$APP_PID" 2>/dev/null; then
    kill "$APP_PID"; wait "$APP_PID" 2>/dev/null || true
  fi
  APP_PID=""
}
cleanup() { stop_app; docker rm -f "$DB_NAME" >/dev/null 2>&1 || true; }
trap cleanup EXIT

sql() { docker exec -e MYSQL_PWD="$DB_PASSWORD" "$DB_NAME" mysql -upartflow partflow -N -e "$1"; }

# 빈 DB를 새로 만든다.
fresh_db() {
  stop_app
  docker rm -f "$DB_NAME" >/dev/null 2>&1 || true
  docker run -d --name "$DB_NAME" -p "127.0.0.1:$DB_PORT:3306" \
    -e MYSQL_RANDOM_ROOT_PASSWORD=yes -e MYSQL_DATABASE=partflow -e MYSQL_USER=partflow -e MYSQL_PASSWORD="$DB_PASSWORD" \
    mysql:8.0 --character-set-server=utf8mb4 --collation-server=utf8mb4_0900_ai_ci >/dev/null
  until sql 'SELECT 1' >/dev/null 2>&1; do sleep 2; done
  sleep 3   # 초기화용 임시 서버가 내려갔다가 다시 뜨는 동안
  until sql 'SELECT 1' >/dev/null 2>&1; do sleep 2; done
}

# 부품다있소를 띄운다. 인자는 추가 실행 옵션(--partflow.bom.explode-strategy=memory 등).
start_app() {
  stop_app
  PARTFLOW_DB_URL="jdbc:mysql://localhost:$DB_PORT/partflow" PARTFLOW_DB_USER=partflow PARTFLOW_DB_PASSWORD="$DB_PASSWORD" \
    LOG_FORMAT="" java -Xms1g -Xmx1g -jar apps/partflow-api/build/libs/partflow-api.jar \
    --server.port="$PORT" --partflow.erp.relay.enabled=false --logging.level.root=WARN "$@" >"$OUT/app.log" 2>&1 &
  APP_PID=$!
  until curl -sf "$BASE_URL/actuator/health" >/dev/null; do
    kill -0 "$APP_PID" 2>/dev/null || { echo "부품다있소가 뜨지 못했습니다. $OUT/app.log 를 보세요"; exit 1; }
    sleep 1
  done
}

datagen() {
  DATAGEN_DB_URL="jdbc:mysql://localhost:$DB_PORT/partflow?rewriteBatchedStatements=true" DATAGEN_DB_USER=partflow \
    DATAGEN_DB_PASSWORD="$DB_PASSWORD" java -jar tools/datagen/build/libs/datagen.jar "$@" | grep -v '^$' || true
}

k6run() {   # 이름 스크립트 [k6 옵션…]. 기준(threshold)을 넘겨도 다음 측정을 계속한다.
  local name=$1 script=$2; shift 2
  k6 run --quiet -e BASE_URL="$BASE_URL" -e NAME="$name" -e OUT="$OUT/$name.json" "$@" "perf/$script" || true
}

warmup() { k6 run --quiet -e BASE_URL="$BASE_URL" -e DURATION=10s "$@" >/dev/null 2>&1 || true; }

bom() {
  echo "== BOM 정전개 (품목 5만, 깊이 6) =="
  fresh_db; start_app
  datagen --items=50000 --depth=6
  local trees; trees=$(sql "SELECT COUNT(*) FROM item WHERE item_code LIKE 'V-G%'")
  echo "품목 $(sql 'SELECT COUNT(*) FROM item')개, BOM $(sql 'SELECT COUNT(*) FROM bom')행, 트리 ${trees}개"
  for strategy in recursive memory; do
    start_app --partflow.bom.explode-strategy=$strategy
    warmup -e TREES="$trees" perf/bom-explode.js
    k6run "bom-$strategy" bom-explode.js -e TREES="$trees"
  done
}

mrp() {
  echo "== MRP 배치 (품목 1만, 계획 1,000건) =="
  for chunk in 100 500 1000; do
    fresh_db; start_app --partflow.mrp.chunk-size=$chunk
    datagen --items=10000 --depth=6 --plans=1000 >/dev/null
    local started ended body
    started=$(python3 -c 'import time; print(time.time())')
    body=$(curl -s -X POST "$BASE_URL/api/mrp/runs")
    ended=$(python3 -c 'import time; print(time.time())')
    python3 - "$chunk" "$started" "$ended" "$body" "$(sql 'SELECT COUNT(*) FROM item')" \
      "$(sql "SELECT COUNT(*) FROM production_plan WHERE status = 'OPEN'")" "$(sql 'SELECT COUNT(*) FROM mrp_result')" \
      "$(sql 'SELECT COUNT(*) FROM purchase_order')" "$OUT/mrp-chunk-$chunk.json" \
      "$(sql "SELECT GROUP_CONCAT(CONCAT(STEP_NAME, '=', TIMESTAMPDIFF(MICROSECOND, START_TIME, END_TIME) DIV 1000) ORDER BY STEP_EXECUTION_ID) FROM BATCH_STEP_EXECUTION")" <<'PY'
import json, sys
chunk, started, ended, body, items, plans, results, orders, out, steps = sys.argv[1:]
run = json.loads(body)
result = {"name": f"mrp-chunk-{chunk}", "chunkSize": int(chunk), "status": run.get("status"),
          "wallSeconds": round(float(ended) - float(started), 2), "durationMs": run.get("durationMs"),
          "stepMs": {name: int(ms) for name, ms in (part.split("=") for part in steps.split(","))},
          "items": int(items), "openPlans": int(plans), "mrpResultRows": int(results), "purchaseOrders": int(orders)}
print(json.dumps(result, ensure_ascii=False))
json.dump(result, open(out, "w"), ensure_ascii=False, indent=2)
PY
  done
}

trace() {
  echo "== LOT 정방향 추적 (lot_consumption 100만 행, 200 RPS) =="
  fresh_db; start_app
  datagen --vehicles=125000 --vehicles-per-lot=200
  echo "lot_consumption $(sql 'SELECT COUNT(*) FROM lot_consumption')행, LOT $(sql "SELECT COUNT(*) FROM lot WHERE lot_no LIKE 'GEN-%'")개"
  warmup perf/trace-forward.js
  k6run trace-with-index trace-forward.js
  echo "idx_lc_lot 인덱스를 지운다"
  sql 'ALTER TABLE lot_consumption DROP INDEX idx_lc_lot'
  sql 'ANALYZE TABLE lot_consumption' >/dev/null
  # 인덱스가 없으면 요청 하나가 100만 행을 훑는다. 200 RPS를 보내되 밀린 요청은 버린다(dropped_iterations로 센다).
  k6run trace-without-index trace-forward.js -e MAX_VUS=200
  sql 'ALTER TABLE lot_consumption ADD KEY idx_lc_lot (lot_id, vehicle_id)'
}

produce() {
  echo "== 차 생산 (동시 50) =="
  for strategy in pessimistic optimistic; do
    fresh_db; start_app --partflow.inventory.lock-strategy=$strategy
    datagen --stock-cars=200000 >/dev/null
    warmup -e VUS=10 perf/produce.js
    k6run "produce-$strategy" produce.js
    if [ "$strategy" = pessimistic ]; then
      # 원인 분석용: 동시 요청 수를 줄이면 응답 시간이 어떻게 달라지는지(요청 하나의 처리 시간과 줄 서는 시간을 나눠 본다)
      k6run "produce-pessimistic-1vu" produce.js -e VUS=1 -e DURATION=15s
      k6run "produce-pessimistic-25vu" produce.js -e VUS=25 -e DURATION=15s
    fi
    echo "  만든 차 $(sql 'SELECT COUNT(*) FROM vehicle')대, 재고와 LOT 잔량 합이 다른 품목 $(sql "SELECT COUNT(*) FROM inventory v WHERE v.on_hand_qty <> (SELECT COALESCE(SUM(l.remaining_qty), 0) FROM lot l WHERE l.item_id = v.item_id AND l.status = 'AVAILABLE')")개"
  done
}

case "${1:-all}" in
  bom) bom ;;
  mrp) mrp ;;
  trace) trace ;;
  produce) produce ;;
  all) bom; mrp; trace; produce ;;
  *) echo "사용법: perf/run.sh [bom|mrp|trace|produce|all]"; exit 1 ;;
esac
