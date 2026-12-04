// LOT 정방향 추적 API(요구사항 8.2): lot_consumption 100만 행, 200 RPS에서 p95 100ms 이하.
// tools/datagen이 만든 LOT(GEN-{슬롯 0~7}-{번호})을 아무거나 골라 그 LOT이 들어간 차를 조회한다.
import http from 'k6/http';
import { check } from 'k6';
import { Rate } from 'k6/metrics';
import { BASE_URL, rate, summary } from './lib.js';

const LOTS_PER_SLOT = Number(__ENV.LOTS_PER_SLOT || 625);
const failed = new Rate('trace_failed');

export const options = {
  scenarios: {
    trace: {
      executor: 'constant-arrival-rate',
      rate: Number(__ENV.RPS || 200), timeUnit: '1s', duration: __ENV.DURATION || '30s',
      preAllocatedVUs: 100, maxVUs: Number(__ENV.MAX_VUS || 400),
    },
  },
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
  thresholds: { http_req_duration: ['p(95)<100'] },
};

export default function () {
  const slot = Math.floor(Math.random() * 8);
  const no = String(1 + Math.floor(Math.random() * LOTS_PER_SLOT)).padStart(7, '0');
  const response = http.get(`${BASE_URL}/api/trace/lots/GEN-${slot}-${no}/vehicles`, {
    tags: { name: 'trace' }, timeout: '30s',
  });
  failed.add(!check(response, { '200': (r) => r.status === 200 }));
}

export function handleSummary(data) {
  return summary(__ENV.NAME || 'trace-forward', data, { failedPct: rate(data, 'trace_failed') });
}
