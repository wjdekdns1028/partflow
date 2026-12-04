import { describe, expect, it } from 'vitest';
import { simNow } from './clock';
import { truckPosition } from './motion';
import { HOUR_MS, parseSim } from './time';
import {
  BLINK_MS, applyEvent, applySnapshot, colorOf, emptyState, hasSuspect, pruneTrucks, slotOf, summarize,
  type WorldState,
} from './world';
import type { Snapshot, WorldEvent } from '../types';

const SUPPLIERS = [
  { code: 'SUP-01', name: '대한시트', status: 'ACTIVE' },
  { code: 'SUP-04', name: '동아전장', status: 'ACTIVE' },
  { code: 'SUP-05', name: '세진타이어', status: 'ACTIVE' },
];

function snapshot(over: Partial<Snapshot> = {}): Snapshot {
  return {
    simTime: '2026-12-02T09:00:00', speed: 5, line: { status: 'RUNNING', reason: null }, producedTotal: 0,
    suppliers: SUPPLIERS, inTransit: [], recentVehicles: [], openIssues: [], suspects: [], ...over,
  };
}

let nextId = 0;
function event(type: string, payload: Record<string, unknown>, simTime = '2026-12-02T09:00:00'): WorldEvent {
  return { eventId: `e${nextId++}`, type, simTime, payload };
}

function ready(over: Partial<Snapshot> = {}): WorldState {
  const state = emptyState();
  applySnapshot(state, snapshot(over), 1000);
  return state;
}

const car = (seq: number, recall = false) => ({
  vin: `KDA1S${String(seq).padStart(6, '0')}`, seq, specCode: 'DA1-STD', producedAt: '2026-12-02T08:00:00', recall,
});

describe('스냅샷(6.6)', () => {
  it('시계, 라인, 생산 누계, 협력사, 트럭, 차, 의심 LOT을 그대로 옮긴다', () => {
    const state = ready({
      line: { status: 'STOPPED', reason: '부품 부족' },
      producedTotal: 37,
      suppliers: [SUPPLIERS[0]!, { code: 'SUP-04', name: '동아전장', status: 'HALTED' }],
      inTransit: [{ deliveryNo: 'DLV-1', supplierCode: 'SUP-04', shippedAt: '2026-12-02T09:00:00', eta: '2026-12-02T14:00:00', late: true }],
      recentVehicles: [car(37, true), car(36)],
      suspects: [{ lotNo: 'TIR-1', supplierCode: 'SUP-05', claimCount: 3 }],
    });

    expect(state.ready).toBe(true);
    expect(state.clock).toEqual({ simTime: parseSim('2026-12-02T09:00:00'), speed: 5, receivedAt: 1000 });
    expect(state.line).toEqual({ status: 'STOPPED', reason: '부품 부족' });
    expect(state.producedTotal).toBe(37);
    expect(state.suppliers.get('SUP-04')?.status).toBe('HALTED');
    expect(state.trucks.get('DLV-1')).toMatchObject({ supplierCode: 'SUP-04', late: true, receivedAt: null });
    expect(state.cars.get(slotOf(37))).toMatchObject({ vin: 'KDA1S000037', recall: true });
    expect(state.cars.get(slotOf(36))?.recall).toBe(false);
    expect(hasSuspect(state, 'SUP-05')).toBe(true);
    expect(hasSuspect(state, 'SUP-04')).toBe(false);
  });

  it('다시 받으면 이전 상태를 통째로 바꾸고, 로그는 남긴다', () => {
    const state = ready({ inTransit: [{ deliveryNo: 'DLV-1', supplierCode: 'SUP-04', shippedAt: '2026-12-02T09:00:00', eta: '2026-12-02T14:00:00', late: false }], recentVehicles: [car(5)] });
    applyEvent(state, event('PO_SENT', { poNo: 'PO-1' }), 2000);

    applySnapshot(state, snapshot({ simTime: '2026-12-03T00:00:00', recentVehicles: [car(9)] }), 5000);

    expect(state.trucks.size).toBe(0);
    expect([...state.cars.values()].map((c) => c.seq)).toEqual([9]);
    expect(state.log).toHaveLength(1);
    expect(state.clock.receivedAt).toBe(5000);
  });
});

describe('주차칸과 차 색(6.2)', () => {
  it('서버가 준 seq로만 정한다: 칸 = seq % 21, 색 = seq % 6', () => {
    expect(slotOf(1)).toBe(1);
    expect(slotOf(21)).toBe(0);
    expect(slotOf(22)).toBe(1);
    expect(colorOf(7)).toBe(1);
    expect(colorOf(12)).toBe(0);
  });

  it('22번째 차는 1번째 차의 칸을 차지한다', () => {
    const state = ready({ producedTotal: 21, recentVehicles: Array.from({ length: 21 }, (_, i) => car(21 - i)) });
    expect(state.cars.size).toBe(21);

    applyEvent(state, event('CAR_PRODUCED', car(22)), 2000);

    expect(state.cars.size).toBe(21);
    expect(state.cars.get(1)?.seq).toBe(22);
    expect(state.producedTotal).toBe(22);
  });

  it('이벤트로 받은 차와 스냅샷으로 복원한 차는 같은 칸이다', () => {
    const live = ready();
    for (let seq = 1; seq <= 30; seq++) {
      applyEvent(live, event('CAR_PRODUCED', car(seq)), 2000);
    }
    // 새로고침: 최근 21대(seq 30..10)가 늦게 만든 순으로 온다
    const restored = ready({ producedTotal: 30, recentVehicles: Array.from({ length: 21 }, (_, i) => car(30 - i)) });

    const slots = (s: WorldState) => [...s.cars.entries()].map(([slot, c]) => `${slot}:${c.vin}`).sort();
    expect(slots(restored)).toEqual(slots(live));
    expect(restored.producedTotal).toBe(live.producedTotal);
  });

  it('늦게 도착한 옛 차의 이벤트가 더 새 차를 밀어내지 않는다', () => {
    const state = ready();
    applyEvent(state, event('CAR_PRODUCED', car(22)), 2000);
    applyEvent(state, event('CAR_PRODUCED', car(1)), 2000);

    expect(state.cars.get(1)?.seq).toBe(22);
    expect(state.producedTotal).toBe(22);
  });
});

describe('이벤트(6.5)', () => {
  it('CLOCK: 시계와 배속을 바꾼다. 로그에는 넣지 않는다', () => {
    const state = ready();
    const result = applyEvent(state, event('CLOCK', { simTime: '2026-12-02T10:00:00', speed: 20 }), 7000);

    expect(result.resync).toBe(false);
    expect(state.clock).toEqual({ simTime: parseSim('2026-12-02T10:00:00'), speed: 20, receivedAt: 7000 });
    expect(state.log).toHaveLength(0);
  });

  it('CLOCK: 배속 0이 오면 화면 시계가 멈춘다', () => {
    const state = ready();
    applyEvent(state, event('CLOCK', { simTime: '2026-12-02T10:00:00', speed: 0 }), 7000);

    expect(simNow(state.clock, 7000 + 60_000)).toBe(parseSim('2026-12-02T10:00:00'));
  });

  it('CLOCK: 시계가 뒤로 가면(시뮬레이터 초기화) 스냅샷을 다시 받으라고 알린다', () => {
    const state = ready();
    expect(applyEvent(state, event('CLOCK', { simTime: '2026-12-01T06:00:00', speed: 0 }), 7000).resync).toBe(true);
  });

  it('TRUCK_DEPARTED → DELIVERY_DELAYED → GOODS_RECEIVED', () => {
    const state = ready();
    applyEvent(state, event('TRUCK_DEPARTED', { deliveryNo: 'DLV-1', supplierCode: 'SUP-04', itemCode: 'P-MTR', qty: 64, shippedAt: '2026-12-02T09:00:00', eta: '2026-12-02T14:00:00', late: false }), 2000);
    expect(state.trucks.get('DLV-1')).toMatchObject({ late: false, eta: parseSim('2026-12-02T14:00:00') });

    applyEvent(state, event('DELIVERY_DELAYED', { deliveryNo: 'DLV-1', eta: '2026-12-02T20:00:00', late: true }), 2000);
    expect(state.trucks.get('DLV-1')).toMatchObject({ late: true, eta: parseSim('2026-12-02T20:00:00') });

    applyEvent(state, event('GOODS_RECEIVED', { deliveryNo: 'DLV-1', lotNo: 'MTR-1', passQty: 64, failQty: 0, onHandQty: 74 }, '2026-12-02T20:00:00'), 2000);
    const truck = state.trucks.get('DLV-1')!;
    expect(truck.receivedAt).toBe(parseSim('2026-12-02T20:00:00'));

    // 하역과 복귀가 끝나면 지운다
    pruneTrucks(state, truck.receivedAt! + HOUR_MS);
    expect(state.trucks.has('DLV-1')).toBe(true);
    pruneTrucks(state, truck.receivedAt! + 20 * HOUR_MS);
    expect(state.trucks.has('DLV-1')).toBe(false);
  });

  it('모르는 납품의 지연·입고는 무시한다(순서가 뒤바뀌어 온 경우)', () => {
    const state = ready();
    applyEvent(state, event('DELIVERY_DELAYED', { deliveryNo: 'DLV-9', eta: '2026-12-02T20:00:00', late: true }), 2000);
    applyEvent(state, event('GOODS_RECEIVED', { deliveryNo: 'DLV-9' }), 2000);

    expect(state.trucks.size).toBe(0);
    expect(state.log).toHaveLength(2);
  });

  it('스냅샷으로 복원한 트럭은 이벤트로 받은 트럭과 같은 위치에 있다', () => {
    const live = ready();
    applyEvent(live, event('TRUCK_DEPARTED', { deliveryNo: 'DLV-1', supplierCode: 'SUP-04', shippedAt: '2026-12-02T09:00:00', eta: '2026-12-02T14:00:00', late: true }), 2000);
    const restored = ready({ inTransit: [{ deliveryNo: 'DLV-1', supplierCode: 'SUP-04', shippedAt: '2026-12-02T09:00:00', eta: '2026-12-02T14:00:00', late: true }] });

    const now = parseSim('2026-12-02T11:00:00');
    expect(truckPosition(restored.trucks.get('DLV-1')!, now)).toEqual(truckPosition(live.trucks.get('DLV-1')!, now));
    expect(restored.trucks.get('DLV-1')).toEqual(live.trucks.get('DLV-1'));
  });

  it('LINE_STOPPED와 LINE_RESUMED', () => {
    const state = ready();
    applyEvent(state, event('LINE_STOPPED', { reason: '부품 부족', missing: [{ itemCode: 'P-MTR', required: 4, available: 0 }] }), 2000);
    expect(state.line).toEqual({ status: 'STOPPED', reason: '부품 부족' });
    expect(state.log[0]?.level).toBe('bad');

    applyEvent(state, event('LINE_RESUMED', {}), 2000);
    expect(state.line).toEqual({ status: 'RUNNING', reason: null });
  });

  it('QUALITY_SUSPECT는 협력사에 의심 표시를 하고, QUALITY_ISSUE가 오면 그 LOT의 표시를 지운다', () => {
    const state = ready({ recentVehicles: [car(3), car(4)] });
    applyEvent(state, event('QUALITY_SUSPECT', { lotNo: 'TIR-1', supplierCode: 'SUP-05', claimCount: 3 }), 2000);
    applyEvent(state, event('QUALITY_SUSPECT', { lotNo: 'TIR-1', supplierCode: 'SUP-05', claimCount: 4 }), 2000);
    expect(hasSuspect(state, 'SUP-05')).toBe(true);
    expect(state.log[0]?.level).toBe('warn');

    applyEvent(state, event('QUALITY_ISSUE', { issueNo: 'QI-1', lotNo: 'TIR-1', supplierCode: 'SUP-05', source: 'SERVICE_CLAIM', affectedCount: 1, affectedVins: ['KDA1S000003'] }), 3000);

    expect(hasSuspect(state, 'SUP-05')).toBe(false);
    expect(state.suppliers.get('SUP-05')?.blinkUntil).toBe(3000 + BLINK_MS);
    expect(state.cars.get(slotOf(3))?.recall).toBe(true);
    expect(state.cars.get(slotOf(4))?.recall).toBe(false);
  });

  it('QUALITY_ISSUE_CLOSED: RELEASE면 빨간 원을 지우고 SCRAP이면 둔다', () => {
    const state = ready({ recentVehicles: [car(3, true), car(4, true)] });

    applyEvent(state, event('QUALITY_ISSUE_CLOSED', { issueNo: 'QI-1', lotNo: 'L1', disposition: 'SCRAP', affectedVins: ['KDA1S000003'] }), 2000);
    expect(state.cars.get(slotOf(3))?.recall).toBe(true);

    applyEvent(state, event('QUALITY_ISSUE_CLOSED', { issueNo: 'QI-2', lotNo: 'L2', disposition: 'RELEASE', affectedVins: ['KDA1S000004'] }), 2000);
    expect(state.cars.get(slotOf(4))?.recall).toBe(false);
    expect(state.cars.get(slotOf(3))?.recall).toBe(true);
  });

  it('SUPPLIER_NOTICE: HALT는 중단, RESUME은 정상, DELAY는 상태를 바꾸지 않는다', () => {
    const state = ready();
    const notice = (type: string) => applyEvent(state, event('SUPPLIER_NOTICE', { supplierCode: 'SUP-04', type, fromAt: '2026-12-02T09:00:00', toAt: null }), 2000);

    notice('HALT');
    expect(state.suppliers.get('SUP-04')?.status).toBe('HALTED');
    notice('DELAY');
    expect(state.suppliers.get('SUP-04')?.status).toBe('HALTED');
    notice('RESUME');
    expect(state.suppliers.get('SUP-04')?.status).toBe('ACTIVE');
  });

  it('PO_SENT, ERP_SENT, ERP_FAILED, 모르는 이벤트는 로그만 남긴다', () => {
    const state = ready();
    const before = JSON.stringify([...state.trucks, ...state.cars, state.line, state.producedTotal]);
    applyEvent(state, event('PO_SENT', { poNo: 'PO-1', supplierCode: 'SUP-04', itemCode: 'P-MTR', qty: 64 }), 2000);
    applyEvent(state, event('ERP_SENT', { outboxId: 1, eventType: 'GOODS_RECEIPT' }), 2000);
    applyEvent(state, event('ERP_FAILED', { outboxId: 2, eventType: 'GOODS_RECEIPT', retryCount: 5, lastError: 'timeout' }), 2000);
    applyEvent(state, event('SOMETHING_NEW', { a: 1 }), 2000);

    expect(JSON.stringify([...state.trucks, ...state.cars, state.line, state.producedTotal])).toBe(before);
    expect(state.log.map((l) => `${l.type}:${l.level}`)).toEqual(['SOMETHING_NEW:info', 'ERP_FAILED:bad', 'ERP_SENT:info', 'PO_SENT:info']);
  });

  it('KPI는 받은 값을 그대로 실적으로 두고 로그에는 넣지 않는다', () => {
    const state = ready();
    expect(state.kpi).toBeNull();
    const kpi = { mode: 'PARTFLOW', seed: 42, revenue: 1_216_000_000, lineStopHours: 3.25, avgInventoryValue: 47_000_000, recallCount: 4, profit: 161_000_000 };

    applyEvent(state, event('KPI', kpi), 2000);

    expect(state.kpi).toEqual(kpi);
    expect(state.log).toHaveLength(0);
  });

  it('스냅샷의 kpi로 실적을 복원하고, 없으면 비운다', () => {
    const kpi = { mode: 'BASELINE', seed: 42, revenue: 100, lineStopHours: 0, avgInventoryValue: 5, recallCount: 0, profit: -3 };
    const state = ready({ kpi });
    expect(state.kpi).toEqual(kpi);

    applySnapshot(state, snapshot({ kpi: null }), 2000);
    expect(state.kpi).toBeNull();
    applySnapshot(state, snapshot(), 3000);
    expect(state.kpi).toBeNull();
  });

  it('로그는 최근 20개만, 새것이 앞이다', () => {
    const state = ready();
    for (let i = 0; i < 25; i++) {
      applyEvent(state, event('PO_SENT', { poNo: `PO-${i}` }), 2000);
    }
    expect(state.log).toHaveLength(20);
    expect(state.log[0]?.summary).toBe('poNo=PO-24');
    expect(state.log[19]?.summary).toBe('poNo=PO-5');
  });

  it('payload가 빈 이벤트도 받는다', () => {
    const state = ready();
    applyEvent(state, { eventId: 'x', type: 'LINE_RESUMED', simTime: '2026-12-02T09:00:00', payload: {} }, 2000);
    expect(state.log[0]?.summary).toBe('');
  });
});

describe('로그 요약', () => {
  it('짧은 값만 키=값으로, 배열은 건수로', () => {
    expect(summarize({ lotNo: 'L1', affectedCount: 2, affectedVins: ['a', 'b'], reason: null, nested: { a: 1 }, late: true }))
      .toBe('lotNo=L1 affectedCount=2 affectedVins=2건 late=true');
  });
});
