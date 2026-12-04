import { config } from '../config';
import type { Comparison } from '../types';

/** 시뮬레이터 제어 API(요구사항 5.5). 배속과 수동 사건만 부탁한다. */
async function call(method: string, path: string, body?: unknown): Promise<Response> {
  let response: Response;
  try {
    response = await fetch(config.simUrl + path, body === undefined ? { method, headers: { Accept: 'application/json' } } : {
      method,
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    });
  } catch {
    throw new Error('시뮬레이터에 연결할 수 없습니다');
  }
  if (!response.ok) {
    let message = `HTTP ${response.status}`;
    try {
      const error = (await response.json()) as { message?: string };
      if (error.message) {
        message = error.message;
      }
    } catch {
      // 본문이 JSON이 아니면 상태 코드만 보여준다
    }
    throw new Error(message);
  }
  return response;
}

const send = async (method: string, path: string, body: unknown): Promise<void> => {
  await call(method, path, body);
};

export const sim = {
  setSpeed: (speed: number): Promise<void> => send('PUT', '/sim/speed', { speed }),
  haltSupplier: (supplierCode: string): Promise<void> =>
    send('POST', '/sim/events', { type: 'SUPPLIER_HALT', supplierCode }),
  /** 화면에 보이는 LOT을 명시해 보낸다(6.3). */
  recallNotice: (supplierCode: string, lotNo: string): Promise<void> =>
    send('POST', '/sim/events', { type: 'SUPPLIER_RECALL_NOTICE', supplierCode, lotNo }),
  /** 그 가상 시각의 기준 방식(BASELINE) 값과 차이(FR-KPI-13). at은 "2026-12-02T09:00:00" 모양이다. */
  compare: async (at: string): Promise<Comparison> =>
    (await (await call('GET', `/sim/report/compare?at=${encodeURIComponent(at)}`)).json()) as Comparison,
};
