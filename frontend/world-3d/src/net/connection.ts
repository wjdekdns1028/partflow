import { Client } from '@stomp/stompjs';
import { config } from '../config';
import type { ConnectionStatus, Snapshot, WorldEvent } from '../types';
import { api } from './api';
import { SyncGate } from './gate';

export interface ConnectionHandlers {
  onSnapshot: (snapshot: Snapshot) => void;
  onEvent: (event: WorldEvent) => void;
  onStatus: (status: ConnectionStatus) => void;
}

/**
 * 부품다있소와의 연결(6.1): /ws에 붙어 /topic/world를 구독하고 스냅샷을 받는다.
 * 끊기면 5초마다 다시 붙고, 붙으면 스냅샷을 다시 받는다(끊긴 동안의 이벤트는 서버가 다시 보내 주지 않는다).
 */
export class WorldConnection {
  private readonly client: Client;
  private readonly gate: SyncGate;
  private retryTimer: number | undefined;

  constructor(private readonly handlers: ConnectionHandlers) {
    this.gate = new SyncGate(handlers.onSnapshot, handlers.onEvent);
    this.client = new Client({
      brokerURL: config.wsUrl,
      reconnectDelay: config.reconnectMs,
      onConnect: () => {
        this.client.subscribe(config.topic, (message) => {
          this.gate.event(JSON.parse(message.body) as WorldEvent);
        });
        this.resync();
      },
      onWebSocketClose: () => {
        window.clearTimeout(this.retryTimer);
        this.handlers.onStatus('reconnecting');
      },
    });
  }

  start(): void {
    this.handlers.onStatus('connecting');
    this.client.activate();
  }

  /** 스냅샷을 다시 받는다(재연결, 시뮬레이터 초기화). 받는 동안의 이벤트는 모아 두었다가 뒤에 적용한다. */
  resync(): void {
    this.gate.begin();
    window.clearTimeout(this.retryTimer);
    api.snapshot().then(
      (snapshot) => {
        if (!this.client.connected) {
          return;     // 그사이 끊겼다. 다시 붙으면 처음부터 받는다
        }
        this.gate.complete(snapshot);
        this.handlers.onStatus('connected');
      },
      () => {
        this.handlers.onStatus('reconnecting');
        if (this.client.connected) {
          this.retryTimer = window.setTimeout(() => this.resync(), config.reconnectMs);
        }
      },
    );
  }
}
