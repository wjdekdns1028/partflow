import '@fontsource/noto-sans-kr/400.css';
import '@fontsource/noto-sans-kr/500.css';
import '@fontsource/noto-sans-kr/700.css';
import './style.css';
import { WorldConnection } from './net/connection';
import { SceneView, type Selection } from './scene/SceneView';
import { simNow } from './state/clock';
import { applyEvent, applySnapshot, emptyState, pruneTrucks } from './state/world';
import type { ConnectionStatus } from './types';

const STATUS_TEXT: Record<ConnectionStatus, string> = {
  connecting: '연결 중…',
  connected: '연결됨',
  reconnecting: '끊김 · 5초마다 재연결',
};

const state = emptyState();
let selection: Selection = { kind: 'factory' };
let status: ConnectionStatus = 'connecting';

const view = new SceneView(document.getElementById('view')!, (selected) => {
  selection = selected;
});
// 이름표는 글꼴이 준비된 뒤에 그린다(늦어도 2.5초 뒤에는 그린다).
void Promise.race([
  document.fonts.load('700 52px "Noto Sans KR"', '다운자동차'),
  new Promise((resolve) => setTimeout(resolve, 2500)),
]).then(() => view.enableLabels(), () => view.enableLabels());

const conn = document.getElementById('conn')!;
const connection = new WorldConnection({
  onSnapshot: (snapshot) => applySnapshot(state, snapshot, performance.now()),
  onEvent: (event) => {
    if (applyEvent(state, event, performance.now()).resync) {
      connection.resync();     // 시계가 뒤로 갔다: 시뮬레이터가 초기화됐다
    }
  },
  onStatus: (next) => {
    status = next;
    conn.textContent = STATUS_TEXT[next];
    conn.dataset.status = next;
  },
});
connection.start();

function frame(realNow: number): void {
  const now = simNow(state.clock, realNow);
  pruneTrucks(state, now);
  view.render(state, now, realNow);
  requestAnimationFrame(frame);
}
requestAnimationFrame(frame);

// 확인용: 브라우저 콘솔에서 현재 장면과 상태를 볼 수 있다(새로고침 전후 비교).
Object.assign(window, {
  __world: {
    state,
    describe: () => ({
      status,
      selection,
      simTime: new Date(simNow(state.clock, performance.now())).toISOString().slice(0, 19),
      speed: state.clock.speed,
      line: state.line.status,
      producedTotal: state.producedTotal,
      suspects: [...state.suspects.keys()].sort(),
      scene: view.describe(),
    }),
  },
});
