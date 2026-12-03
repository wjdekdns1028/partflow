import { describe, expect, it } from 'vitest';
import { carProgress, truckPosition } from './motion';
import { HOUR_MS, parseSim } from './time';

const shippedAt = parseSim('2026-12-02T09:00:00');
const eta = parseSim('2026-12-02T14:00:00');       // 5시간 길

describe('트럭 위치(6.5)', () => {
  it('가는 길은 (지금 − shippedAt) / (eta − shippedAt)', () => {
    const truck = { shippedAt, eta, receivedAt: null };
    expect(truckPosition(truck, shippedAt).progress).toBe(0);
    expect(truckPosition(truck, shippedAt + 2.5 * HOUR_MS).progress).toBe(0.5);
    expect(truckPosition(truck, eta).progress).toBe(1);
  });

  it('입고 이벤트가 오기 전에는 도크에서 기다린다', () => {
    const truck = { shippedAt, eta, receivedAt: null };
    expect(truckPosition(truck, eta + 10 * HOUR_MS)).toEqual({ progress: 1, returning: false, done: false });
  });

  it('지연으로 eta가 늦춰지면 같은 시각의 위치가 뒤로 물러난다', () => {
    const delayed = { shippedAt, eta: eta + 5 * HOUR_MS, receivedAt: null };
    expect(truckPosition(delayed, shippedAt + 2.5 * HOUR_MS).progress).toBe(0.25);
  });

  it('입고 뒤 0.6시간은 하역하고, 그 뒤 돌아가서 사라진다', () => {
    const truck = { shippedAt, eta, receivedAt: eta };
    expect(truckPosition(truck, eta + 0.3 * HOUR_MS)).toEqual({ progress: 1, returning: false, done: false });
    const halfway = truckPosition(truck, eta + (0.6 + 2) * HOUR_MS);     // 복귀는 4시간(5 × 0.8)
    expect(halfway.returning).toBe(true);
    expect(halfway.progress).toBeCloseTo(0.5);
    expect(halfway.done).toBe(false);
    expect(truckPosition(truck, eta + (0.6 + 4) * HOUR_MS).done).toBe(true);
  });

  it('스냅샷으로 복원한 트럭은 같은 시각에 같은 위치다', () => {
    const fromEvent = { shippedAt, eta, receivedAt: null };
    const fromSnapshot = { shippedAt: parseSim('2026-12-02T09:00:00'), eta: parseSim('2026-12-02T14:00:00'), receivedAt: null };
    const now = shippedAt + 1.7 * HOUR_MS;
    expect(truckPosition(fromSnapshot, now)).toEqual(truckPosition(fromEvent, now));
  });
});

describe('차 이동(6.5)', () => {
  it('1.5시간 동안 출구에서 주차칸으로 간다', () => {
    expect(carProgress(shippedAt, shippedAt)).toBe(0);
    expect(carProgress(shippedAt, shippedAt + 0.75 * HOUR_MS)).toBe(0.5);
    expect(carProgress(shippedAt, shippedAt + 1.5 * HOUR_MS)).toBe(1);
    expect(carProgress(shippedAt, shippedAt + 100 * HOUR_MS)).toBe(1);
  });
});
