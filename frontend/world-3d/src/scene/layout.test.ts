import { describe, expect, it } from 'vitest';
import { CAR_COLORS, SPOTS, SUPPLIER_SITES } from './layout';
import { COLOR_COUNT, SLOT_COUNT } from '../state/world';

describe('장면 자리(6.2)', () => {
  it('주차칸은 7×3 = 21칸이고 서로 겹치지 않는다', () => {
    expect(SPOTS).toHaveLength(SLOT_COUNT);
    expect(new Set(SPOTS.map((p) => p.join(','))).size).toBe(21);
  });

  it('차 색은 6종이다', () => {
    expect(CAR_COLORS).toHaveLength(COLOR_COUNT);
  });

  it('협력사 6곳의 위치는 5.2 표와 같다', () => {
    expect(Object.fromEntries(Object.entries(SUPPLIER_SITES).map(([code, s]) => [code, s.pos]))).toEqual({
      'SUP-01': [-28, -18], 'SUP-02': [-17, -27], 'SUP-03': [-6, -32],
      'SUP-04': [6, -32], 'SUP-05': [17, -27], 'SUP-06': [28, -18],
    });
  });
});
