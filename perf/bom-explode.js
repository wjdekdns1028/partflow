// BOM 정전개 API(요구사항 8.2): 품목 5만, 깊이 6에서 p95 200ms 이하.
// tools/datagen이 만든 제품 트리(V-G00000-1 …)를 아무거나 골라 전개한다. TREES는 만든 트리 수다.
import http from 'k6/http';
import { check } from 'k6';
import { Rate } from 'k6/metrics';
import { BASE_URL, rate, summary } from './lib.js';

const TREES = Number(__ENV.TREES || 393);
const failed = new Rate('explode_failed');

export const options = {
  scenarios: {
    explode: {
      executor: 'constant-arrival-rate',
      rate: Number(__ENV.RPS || 50), timeUnit: '1s', duration: __ENV.DURATION || '30s',
      preAllocatedVUs: 50, maxVUs: 200,
    },
  },
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
  thresholds: { http_req_duration: ['p(95)<200'] },
};

export default function () {
  const tree = String(Math.floor(Math.random() * TREES)).padStart(5, '0');
  const response = http.get(`${BASE_URL}/api/boms/V-G${tree}-1/explode`, { tags: { name: 'explode' } });
  // 깊이 6, 가지 2개: 루트 아래에 자식이 2개 있어야 한다
  const ok = check(response, {
    '200': (r) => r.status === 200,
    '자식 2개': (r) => r.status === 200 && r.json('children').length === 2,
  });
  failed.add(!ok);
}

export function handleSummary(data) {
  return summary(__ENV.NAME || 'bom-explode', data, { failedPct: rate(data, 'explode_failed') });
}
