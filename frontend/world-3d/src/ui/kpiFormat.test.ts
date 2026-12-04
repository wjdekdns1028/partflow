import { describe, expect, it } from 'vitest';
import { formatDiff, formatValue, formatWon, hourOf } from './kpiFormat';
import { parseSim } from '../state/time';

describe('실적 보드의 표시 형식(FR-KPI-12, 13)', () => {
  it('금액은 억 원으로, 1억 미만은 만 원으로 적는다', () => {
    expect(formatWon(1_216_000_000)).toBe('12.16억 원');
    expect(formatWon(47_398_285)).toBe('4,740만 원');
    expect(formatWon(-207_000_000)).toBe('-2.07억 원');
    expect(formatWon(0)).toBe('0만 원');
  });

  it('시간과 대수', () => {
    expect(formatValue('hours', 65)).toBe('65.0시간');
    expect(formatValue('cars', 224)).toBe('224대');
  });

  it('차이는 부호와 함께, 어느 쪽이 유리한지는 받은 값을 글로 쓴다', () => {
    expect(formatDiff('won', 120_000_000, 'PARTFLOW')).toBe('+1.20억 원, 부품다있소 유리');
    expect(formatDiff('won', -476_000_000, 'BASELINE')).toBe('-4.76억 원, 기준 방식 유리');
    expect(formatDiff('hours', 65, 'BASELINE')).toBe('+65.0시간, 기준 방식 유리');
    expect(formatDiff('cars', -224, 'PARTFLOW')).toBe('-224대, 부품다있소 유리');
    expect(formatDiff('cars', 0, 'SAME')).toBe('같음');
  });

  it('비교를 부탁할 가상 시각은 정각으로 내린다', () => {
    expect(hourOf(parseSim('2026-12-02T09:47:10'))).toBe('2026-12-02T09:00:00');
  });
});
