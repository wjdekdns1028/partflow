// 차 생산 API(요구사항 8.2): 동시 50 요청에서 p95 300ms 이하, 에러율 1% 이하(재고 부족 제외).
// tools/datagen --stock-cars로 넣은 재고와 계획으로 DA1-STD를 만든다.
// 낙관적 락 측정에서는 503(LOCK_CONFLICT)을 허용하고 성공률을 따로 기록한다.
import http from 'k6/http';
import { Counter, Rate, Trend } from 'k6/metrics';
import { BASE_URL, count, rate, summary } from './lib.js';

const created = new Counter('produce_created');
const conflict = new Counter('produce_lock_conflict');
const shortage = new Counter('produce_insufficient_stock');
const errors = new Rate('produce_errors');          // 201, 503(락 충돌), 409(재고 부족)가 아닌 응답
const success = new Rate('produce_success');        // 201의 비율
const createdDuration = new Trend('produce_created_duration', true);

export const options = {
  scenarios: {
    produce: { executor: 'constant-vus', vus: Number(__ENV.VUS || 50), duration: __ENV.DURATION || '30s' },
  },
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
  thresholds: { http_req_duration: ['p(95)<300'], produce_errors: ['rate<0.01'] },
};

export default function () {
  const response = http.post(`${BASE_URL}/api/vehicles`, JSON.stringify({ specCode: 'DA1-STD' }), {
    headers: { 'Content-Type': 'application/json' }, tags: { name: 'produce' }, timeout: '60s',
    responseCallback: http.expectedStatuses(201, 409, 503),
  });
  success.add(response.status === 201);
  if (response.status === 201) {
    created.add(1);
    createdDuration.add(response.timings.duration);
  } else if (response.status === 503) {
    conflict.add(1);
  } else if (response.status === 409) {
    shortage.add(1);
  }
  errors.add(![201, 409, 503].includes(response.status));
}

export function handleSummary(data) {
  const ok = data.metrics.produce_created_duration ? data.metrics.produce_created_duration.values : {};
  return summary(__ENV.NAME || 'produce', data, {
    created: count(data, 'produce_created'),
    lockConflict503: count(data, 'produce_lock_conflict'),
    insufficientStock409: count(data, 'produce_insufficient_stock'),
    successPct: rate(data, 'produce_success'),
    errorPct: rate(data, 'produce_errors'),
    createdP95Ms: ok['p(95)'] === undefined ? null : Math.round(ok['p(95)'] * 100) / 100,
  });
}
