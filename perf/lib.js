// k6 스크립트 공통: 결과 요약을 한 줄과 JSON 파일로 남긴다.
// 실행: k6 run -e BASE_URL=http://localhost:18080 -e OUT=reports/perf/이름.json perf/스크립트.js

export const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';

const round = (value) => (value === undefined || value === null ? null : Math.round(value * 100) / 100);

export function summary(name, data, extra = {}) {
  const duration = data.metrics.http_req_duration ? data.metrics.http_req_duration.values : {};
  const requests = data.metrics.http_reqs ? data.metrics.http_reqs.values : {};
  const result = {
    name,
    requests: requests.count || 0,
    rps: round(requests.rate),
    avgMs: round(duration.avg),
    p50Ms: round(duration.med),
    p95Ms: round(duration['p(95)']),
    p99Ms: round(duration['p(99)']),
    maxMs: round(duration.max),
    droppedIterations: data.metrics.dropped_iterations ? data.metrics.dropped_iterations.values.count : 0,
    ...extra,
  };
  const out = { stdout: `${JSON.stringify(result)}\n` };
  if (__ENV.OUT) {
    out[__ENV.OUT] = JSON.stringify(result, null, 2);
  }
  return out;
}

export function rate(data, metric) {
  return data.metrics[metric] ? round(data.metrics[metric].values.rate * 100) : null;
}

export function count(data, metric) {
  return data.metrics[metric] ? data.metrics[metric].values.count : 0;
}
