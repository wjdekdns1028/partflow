import { config } from '../config';

/** 시뮬레이터 제어 API(요구사항 5.5). 배속과 수동 사건만 부탁한다. */
async function call(method: string, path: string, body: unknown): Promise<void> {
  let response: Response;
  try {
    response = await fetch(config.simUrl + path, {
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
}

export const sim = {
  setSpeed: (speed: number): Promise<void> => call('PUT', '/sim/speed', { speed }),
  haltSupplier: (supplierCode: string): Promise<void> =>
    call('POST', '/sim/events', { type: 'SUPPLIER_HALT', supplierCode }),
  /** 화면에 보이는 LOT을 명시해 보낸다(6.3). */
  recallNotice: (supplierCode: string, lotNo: string): Promise<void> =>
    call('POST', '/sim/events', { type: 'SUPPLIER_RECALL_NOTICE', supplierCode, lotNo }),
};
