import { describe, expect, it } from 'vitest';
import { RecentIds } from './dedupe';

describe('eventId 중복 제거(6.4)', () => {
  it('처음 본 id는 true, 다시 보면 false', () => {
    const ids = new RecentIds();
    expect(ids.add('a')).toBe(true);
    expect(ids.add('a')).toBe(false);
    expect(ids.add('b')).toBe(true);
  });

  it('최근 500개만 기억한다', () => {
    const ids = new RecentIds(500);
    for (let i = 0; i < 500; i++) {
      ids.add(`e${i}`);
    }
    expect(ids.add('e0')).toBe(false);      // 아직 기억한다
    ids.add('e500');                        // 501번째: 가장 오래된 e0을 잊는다
    expect(ids.add('e0')).toBe(true);
    expect(ids.add('e499')).toBe(false);
  });
});
