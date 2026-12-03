import { RecentIds } from '../state/dedupe';
import type { Snapshot, WorldEvent } from '../types';

/**
 * 스냅샷과 이벤트의 순서를 맞춘다(6.1).
 *
 * 구독은 스냅샷을 받기 전에 시작한다. 스냅샷을 기다리는 동안 온 이벤트는 모아 두었다가, 스냅샷을 적용한 뒤에
 * 순서대로 적용한다. 그사이의 이벤트를 놓치지 않고, 스냅샷보다 먼저 적용해 덮어써지지도 않는다.
 * 중복 이벤트(eventId)는 여기서 걸러낸다(6.4).
 */
export class SyncGate {
  private readonly seen = new RecentIds(500);
  private buffer: WorldEvent[] | null = [];

  constructor(
    private readonly onSnapshot: (snapshot: Snapshot) => void,
    private readonly onEvent: (event: WorldEvent) => void,
  ) {}

  /** 스냅샷을 (다시) 받기 시작한다. 지금부터 오는 이벤트는 모아 둔다. */
  begin(): void {
    if (this.buffer === null) {
      this.buffer = [];
    }
  }

  /** 스냅샷을 받는 중인지. */
  get syncing(): boolean {
    return this.buffer !== null;
  }

  event(event: WorldEvent): void {
    if (!this.seen.add(event.eventId)) {
      return;
    }
    if (this.buffer !== null) {
      this.buffer.push(event);
    } else {
      this.onEvent(event);
    }
  }

  /** 스냅샷이 왔다. 적용하고, 모아 둔 이벤트를 이어서 적용한다. */
  complete(snapshot: Snapshot): void {
    const buffered = this.buffer ?? [];
    this.buffer = null;
    this.onSnapshot(snapshot);
    for (const event of buffered) {
      this.onEvent(event);
    }
  }
}
