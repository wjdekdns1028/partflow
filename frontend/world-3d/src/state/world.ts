import type { ClockBase } from './clock';
import { truckPosition } from './motion';
import { parseSim } from './time';
import type { Kpi, Snapshot, WorldEvent } from '../types';

/**
 * 화면 상태. 스냅샷과 이벤트에 담긴 값을 그대로 옮겨 담는다.
 * 재고·발주·불량을 여기서 계산하지 않는다(3D 월드에는 업무 로직을 넣지 않는다).
 */

export const SLOT_COUNT = 21;
export const COLOR_COUNT = 6;
export const LOG_SIZE = 20;
/** 불량이 발생한 협력사가 깜박이는 실제 시간(ms). */
export const BLINK_MS = 6000;

/** 주차칸과 차 색은 서버가 준 생산 순번으로만 정한다(6.2). */
export const slotOf = (seq: number): number => seq % SLOT_COUNT;
export const colorOf = (seq: number): number => seq % COLOR_COUNT;

export interface Truck {
  deliveryNo: string;
  supplierCode: string;
  shippedAt: number;
  eta: number;
  late: boolean;
  receivedAt: number | null;
}

export interface Car {
  vin: string;
  seq: number;
  specCode: string;
  producedAt: number;
  recall: boolean;
}

export interface SupplierView {
  code: string;
  name: string;
  status: string;
  /** 이 실제 시각(ms)까지 빨갛게 깜박인다. */
  blinkUntil: number;
}

export type LogLevel = 'info' | 'warn' | 'bad';

export interface LogEntry {
  eventId: string;
  simTime: number;
  type: string;
  summary: string;
  level: LogLevel;
}

export interface WorldState {
  /** 스냅샷을 한 번이라도 받았는지. */
  ready: boolean;
  clock: ClockBase;
  line: { status: string; reason: string | null };
  producedTotal: number;
  suppliers: Map<string, SupplierView>;
  trucks: Map<string, Truck>;
  /** 주차칸 번호 → 그 칸의 차. */
  cars: Map<number, Car>;
  /** 의심 LOT 번호 → 협력사 코드. */
  suspects: Map<string, string | null>;
  /** 시뮬레이터가 보낸 마지막 실적. 받은 적이 없으면 null. */
  kpi: Kpi | null;
  /** 최근 이벤트, 새것이 앞. */
  log: LogEntry[];
  /** 상태가 바뀔 때마다 1씩 오른다. 화면이 다시 그릴지 판단하는 데 쓴다. */
  version: number;
}

export function emptyState(): WorldState {
  return {
    ready: false,
    clock: { simTime: 0, speed: 0, receivedAt: 0 },
    line: { status: 'RUNNING', reason: null },
    producedTotal: 0,
    suppliers: new Map(),
    trucks: new Map(),
    cars: new Map(),
    suspects: new Map(),
    kpi: null,
    log: [],
    version: 0,
  };
}

/** 스냅샷(6.6)으로 상태를 통째로 바꾼다. 이벤트 로그와 깜박임은 스냅샷에 없으므로 그대로 둔다. */
export function applySnapshot(state: WorldState, snapshot: Snapshot, realNow: number): void {
  state.ready = true;
  state.clock = { simTime: parseSim(snapshot.simTime), speed: snapshot.speed, receivedAt: realNow };
  state.line = { status: snapshot.line.status, reason: snapshot.line.reason };
  state.producedTotal = snapshot.producedTotal;

  const suppliers = new Map<string, SupplierView>();
  for (const s of snapshot.suppliers) {
    suppliers.set(s.code, {
      code: s.code, name: s.name, status: s.status, blinkUntil: state.suppliers.get(s.code)?.blinkUntil ?? 0,
    });
  }
  state.suppliers = suppliers;

  state.trucks = new Map();
  for (const d of snapshot.inTransit) {
    state.trucks.set(d.deliveryNo, {
      deliveryNo: d.deliveryNo, supplierCode: d.supplierCode, shippedAt: parseSim(d.shippedAt),
      eta: parseSim(d.eta), late: d.late, receivedAt: null,
    });
  }

  state.cars = new Map();
  for (const v of snapshot.recentVehicles) {
    placeCar(state, { vin: v.vin, seq: v.seq, specCode: v.specCode, producedAt: parseSim(v.producedAt), recall: v.recall });
  }

  state.suspects = new Map(snapshot.suspects.map((s) => [s.lotNo, s.supplierCode]));
  state.kpi = snapshot.kpi ?? null;
  state.version++;
}

export interface ApplyResult {
  /** 시계가 뒤로 갔다(시뮬레이터 초기화). 스냅샷을 다시 받아야 한다. */
  resync: boolean;
}

const str = (v: unknown): string => (typeof v === 'string' ? v : v === null || v === undefined ? '' : String(v));
const num = (v: unknown): number => (typeof v === 'number' ? v : Number(v));
const strs = (v: unknown): string[] => (Array.isArray(v) ? v.map(str) : []);

/** 이벤트 하나(6.5)를 상태에 반영한다. 순서가 뒤바뀌어 대상이 없는 이벤트는 로그에만 남는다. */
export function applyEvent(state: WorldState, event: WorldEvent, realNow: number): ApplyResult {
  const p = event.payload ?? {};
  const eventTime = parseSim(event.simTime);
  let resync = false;
  let level: LogLevel = 'info';

  switch (event.type) {
    case 'CLOCK': {
      const simTime = parseSim(str(p.simTime));
      if (simTime < state.clock.simTime) {
        resync = true;
      }
      state.clock = { simTime, speed: num(p.speed), receivedAt: realNow };
      break;
    }
    case 'TRUCK_DEPARTED':
      state.trucks.set(str(p.deliveryNo), {
        deliveryNo: str(p.deliveryNo), supplierCode: str(p.supplierCode), shippedAt: parseSim(str(p.shippedAt)),
        eta: parseSim(str(p.eta)), late: p.late === true, receivedAt: null,
      });
      break;
    case 'DELIVERY_DELAYED': {
      const truck = state.trucks.get(str(p.deliveryNo));
      if (truck) {
        truck.eta = parseSim(str(p.eta));
        truck.late = p.late === true;
      }
      level = 'warn';
      break;
    }
    case 'GOODS_RECEIVED': {
      const truck = state.trucks.get(str(p.deliveryNo));
      if (truck && truck.receivedAt === null) {
        truck.receivedAt = eventTime;
      }
      break;
    }
    case 'CAR_PRODUCED': {
      const seq = num(p.seq);
      placeCar(state, {
        vin: str(p.vin), seq, specCode: str(p.specCode), producedAt: parseSim(str(p.producedAt)),
        recall: p.recall === true,
      });
      // 생산 누계는 서버가 준 순번 중 가장 큰 값이다(이벤트가 뒤바뀌어 와도 줄지 않는다).
      state.producedTotal = Math.max(state.producedTotal, seq);
      break;
    }
    case 'LINE_STOPPED':
      state.line = { status: 'STOPPED', reason: str(p.reason) || null };
      level = 'bad';
      break;
    case 'LINE_RESUMED':
      state.line = { status: 'RUNNING', reason: null };
      break;
    case 'QUALITY_ISSUE': {
      const supplier = state.suppliers.get(str(p.supplierCode));
      if (supplier) {
        supplier.blinkUntil = realNow + BLINK_MS;
      }
      markRecall(state, strs(p.affectedVins), true);
      state.suspects.delete(str(p.lotNo));
      level = 'bad';
      break;
    }
    case 'QUALITY_ISSUE_CLOSED':
      if (str(p.disposition) === 'RELEASE') {
        markRecall(state, strs(p.affectedVins), false);
      }
      break;
    case 'QUALITY_SUSPECT':
      state.suspects.set(str(p.lotNo), str(p.supplierCode) || null);
      level = 'warn';
      break;
    case 'SUPPLIER_NOTICE': {
      const supplier = state.suppliers.get(str(p.supplierCode));
      const type = str(p.type);
      if (supplier && type === 'HALT') {
        supplier.status = 'HALTED';
      } else if (supplier && type === 'RESUME') {
        supplier.status = 'ACTIVE';
      }
      level = type === 'HALT' ? 'warn' : 'info';
      break;
    }
    case 'ERP_FAILED':
      level = 'bad';
      break;
    case 'KPI':
      // 받은 값을 그대로 둔다. 여기서 더하거나 빼지 않는다(FR-KPI-12).
      state.kpi = {
        mode: str(p.mode), seed: num(p.seed), revenue: num(p.revenue), lineStopHours: num(p.lineStopHours),
        avgInventoryValue: num(p.avgInventoryValue), recallCount: num(p.recallCount), profit: num(p.profit),
      };
      break;
    default:
      // PO_SENT, ERP_SENT, 그리고 아직 모르는 이벤트: 로그만
      break;
  }

  // CLOCK과 KPI는 가상 1시간마다 와서 로그를 덮어 버리므로 로그에 넣지 않는다(상단 바와 실적 보드가 보여준다).
  if (event.type !== 'CLOCK' && event.type !== 'KPI') {
    state.log.unshift({ eventId: event.eventId, simTime: eventTime, type: event.type, summary: summarize(p), level });
    state.log.length = Math.min(state.log.length, LOG_SIZE);
  }
  state.version++;
  return { resync };
}

/** 같은 칸에 더 새 차가 이미 있으면 두고, 아니면 그 칸에 놓는다(21대 전의 차를 밀어낸다). */
function placeCar(state: WorldState, car: Car): void {
  const slot = slotOf(car.seq);
  const current = state.cars.get(slot);
  if (!current || current.seq <= car.seq) {
    state.cars.set(slot, car);
  }
}

function markRecall(state: WorldState, vins: string[], recall: boolean): void {
  if (vins.length === 0) {
    return;
  }
  const affected = new Set(vins);
  for (const car of state.cars.values()) {
    if (affected.has(car.vin)) {
      car.recall = recall;
    }
  }
}

/** 복귀까지 끝난 트럭을 지운다. */
export function pruneTrucks(state: WorldState, now: number): void {
  for (const [deliveryNo, truck] of state.trucks) {
    if (truckPosition(truck, now).done) {
      state.trucks.delete(deliveryNo);
      state.version++;
    }
  }
}

/** 의심 LOT이 하나라도 있는 협력사인지. */
export function hasSuspect(state: WorldState, supplierCode: string): boolean {
  for (const code of state.suspects.values()) {
    if (code === supplierCode) {
      return true;
    }
  }
  return false;
}

/** 로그 한 줄에 쓸 payload 요약: 값이 짧은 필드만 "키=값"으로. 배열은 개수만. */
export function summarize(payload: Record<string, unknown>): string {
  const parts: string[] = [];
  for (const [key, value] of Object.entries(payload)) {
    if (value === null || value === undefined) {
      continue;
    }
    if (Array.isArray(value)) {
      parts.push(`${key}=${value.length}건`);
    } else if (typeof value === 'object') {
      continue;
    } else {
      parts.push(`${key}=${String(value)}`);
    }
  }
  return parts.join(' ');
}
