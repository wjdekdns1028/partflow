import { describe, expect, it } from 'vitest';
import { SyncGate } from './gate';
import type { Snapshot, WorldEvent } from '../types';

const snapshot = { simTime: '2026-12-01T06:00:00' } as Snapshot;
const event = (eventId: string): WorldEvent => ({ eventId, type: 'PO_SENT', simTime: '2026-12-01T06:00:00', payload: {} });

function gate(): { gate: SyncGate; calls: string[] } {
  const calls: string[] = [];
  return { calls, gate: new SyncGate(() => calls.push('snapshot'), (e) => calls.push(e.eventId)) };
}

describe('스냅샷과 이벤트의 순서(6.1)', () => {
  it('스냅샷을 받기 전에 온 이벤트는 스냅샷 뒤에 순서대로 적용한다', () => {
    const { gate: g, calls } = gate();
    g.event(event('a'));
    g.event(event('b'));
    expect(calls).toEqual([]);

    g.complete(snapshot);
    expect(calls).toEqual(['snapshot', 'a', 'b']);
  });

  it('스냅샷을 받은 뒤의 이벤트는 바로 적용한다', () => {
    const { gate: g, calls } = gate();
    g.complete(snapshot);
    g.event(event('a'));
    expect(calls).toEqual(['snapshot', 'a']);
    expect(g.syncing).toBe(false);
  });

  it('같은 eventId는 한 번만 적용한다', () => {
    const { gate: g, calls } = gate();
    g.event(event('a'));
    g.event(event('a'));
    g.complete(snapshot);
    g.event(event('a'));
    g.event(event('b'));
    expect(calls).toEqual(['snapshot', 'a', 'b']);
  });

  it('다시 연결되면 스냅샷을 다시 받을 때까지 이벤트를 모아 둔다', () => {
    const { gate: g, calls } = gate();
    g.complete(snapshot);
    g.event(event('a'));

    g.begin();                    // 재연결
    expect(g.syncing).toBe(true);
    g.event(event('b'));
    expect(calls).toEqual(['snapshot', 'a']);

    g.complete(snapshot);
    expect(calls).toEqual(['snapshot', 'a', 'snapshot', 'b']);
  });

  it('스냅샷을 받는 중에 begin을 또 불러도 모아 둔 이벤트를 버리지 않는다', () => {
    const { gate: g, calls } = gate();
    g.event(event('a'));
    g.begin();
    g.complete(snapshot);
    expect(calls).toEqual(['snapshot', 'a']);
  });
});
