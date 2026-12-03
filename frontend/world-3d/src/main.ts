import { simNow } from './state/clock';
import { applyEvent, applySnapshot, emptyState } from './state/world';
import { WorldConnection } from './net/connection';
import type { ConnectionStatus } from './types';

const STATUS_TEXT: Record<ConnectionStatus, string> = {
  connecting: '연결 중…',
  connected: '연결됨',
  reconnecting: '끊김 · 5초마다 재연결',
};

const state = emptyState();
const conn = document.getElementById('conn')!;

const connection = new WorldConnection({
  onSnapshot: (snapshot) => applySnapshot(state, snapshot, performance.now()),
  onEvent: (event) => {
    if (applyEvent(state, event, performance.now()).resync) {
      connection.resync();
    }
  },
  onStatus: (status) => {
    conn.textContent = STATUS_TEXT[status];
    conn.dataset.status = status;
  },
});
connection.start();

// 확인용: 브라우저 콘솔에서 현재 상태를 볼 수 있다.
Object.assign(window, { __world: { state, simNow: () => simNow(state.clock, performance.now()) } });
