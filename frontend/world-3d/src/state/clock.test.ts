import { describe, expect, it } from 'vitest';
import { simNow } from './clock';
import { HOUR_MS, formatSim, parseSim, shortSim } from './time';

const base = parseSim('2026-12-02T09:00:00');

describe('가상 시각 보간(6.1)', () => {
  it('마지막 CLOCK + 경과 실제 초 × 배속 시간이다', () => {
    const clock = { simTime: base, speed: 1, receivedAt: 10_000 };
    expect(simNow(clock, 10_000)).toBe(base);
    expect(simNow(clock, 10_500)).toBe(base + HOUR_MS / 2);
  });

  it('배속이 크면 그만큼 빨리 간다', () => {
    const clock = { simTime: base, speed: 20, receivedAt: 0 };
    expect(simNow(clock, 25)).toBe(base + HOUR_MS / 2);       // 20배속: 실제 50ms가 가상 1시간
  });

  it('다음 CLOCK이 늦어도 1시간을 넘겨 앞서가지 않는다', () => {
    const clock = { simTime: base, speed: 5, receivedAt: 0 };
    expect(simNow(clock, 200)).toBe(base + HOUR_MS);
    expect(simNow(clock, 60_000)).toBe(base + HOUR_MS);
  });

  it('배속 0이면 시간이 지나도 멈춰 있다', () => {
    const clock = { simTime: base, speed: 0, receivedAt: 0 };
    expect(simNow(clock, 0)).toBe(base);
    expect(simNow(clock, 3_600_000)).toBe(base);
  });

  it('받은 시각보다 이른 실제 시각이 들어와도 뒤로 가지 않는다', () => {
    expect(simNow({ simTime: base, speed: 5, receivedAt: 1000 }, 500)).toBe(base);
  });
});

describe('가상 시각 문자열', () => {
  it('초가 있든 없든 읽는다', () => {
    expect(parseSim('2026-12-02T09:00')).toBe(parseSim('2026-12-02T09:00:00'));
    expect(parseSim('2026-12-02T10:00:00') - parseSim('2026-12-02T09:00:00')).toBe(HOUR_MS);
  });

  it('표시는 월-일 시:분이고 실행 환경의 시간대와 무관하다', () => {
    expect(formatSim(parseSim('2026-12-02T09:20:00'))).toBe('12-02 09:20');
    expect(formatSim(parseSim('2026-12-31T23:59:00') + 60_000)).toBe('01-01 00:00');
    expect(shortSim(null)).toBe('-');
  });

  it('읽을 수 없는 값은 오류다', () => {
    expect(() => parseSim('어제')).toThrow();
  });
});
