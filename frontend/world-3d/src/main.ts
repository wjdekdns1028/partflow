import '@fontsource/noto-sans-kr/400.css';
import '@fontsource/noto-sans-kr/500.css';
import '@fontsource/noto-sans-kr/700.css';
import './style.css';
import { WorldConnection } from './net/connection';
import { sim } from './net/sim';
import { SceneView, type Selection } from './scene/SceneView';
import { simNow } from './state/clock';
import { applyEvent, applySnapshot, emptyState, pruneTrucks } from './state/world';
import type { ConnectionStatus } from './types';
import { InfoPanel } from './ui/InfoPanel';
import { KpiBoard } from './ui/KpiBoard';
import { LogView } from './ui/LogView';
import { TopBar } from './ui/TopBar';

const STATUS_TEXT: Record<ConnectionStatus, string> = {
  connecting: '연결 중…',
  connected: '연결됨',
  reconnecting: '끊김 · 5초마다 재연결',
};

const state = emptyState();
let selection: Selection = { kind: 'factory' };
let status: ConnectionStatus = 'connecting';

const topBar = new TopBar(document.getElementById('topbar')!, (speed) => sim.setSpeed(speed));
const logView = new LogView(document.getElementById('log')!);
const kpiBoard = new KpiBoard(document.getElementById('kpi')!, sim.compare);
const panel = new InfoPanel(document.getElementById('info')!, {
  haltSupplier: sim.haltSupplier,
  recallNotice: sim.recallNotice,
  onError: (e) => topBar.showError(e),
});
const view = new SceneView(document.getElementById('view')!, (selected) => {
  selection = selected;
  panel.select(selected);
});
// 이름표는 글꼴이 준비된 뒤에 그린다(늦어도 2.5초 뒤에는 그린다).
void Promise.race([
  document.fonts.load('700 52px "Noto Sans KR"', '다운자동차'),
  new Promise((resolve) => setTimeout(resolve, 2500)),
]).then(() => view.enableLabels(), () => view.enableLabels());

const conn = document.getElementById('conn')!;
const connection = new WorldConnection({
  onSnapshot: (snapshot) => {
    applySnapshot(state, snapshot, performance.now());
    panel.refreshSoon();     // 처음 붙었을 때와 다시 붙었을 때 패널도 새로 받는다
  },
  onEvent: (event) => {
    if (applyEvent(state, event, performance.now()).resync) {
      connection.resync();     // 시계가 뒤로 갔다: 시뮬레이터가 초기화됐다
    }
    if (event.type !== 'CLOCK' && event.type !== 'KPI') {
      panel.refreshSoon();   // 열린 패널의 값은 다시 조회해서 맞춘다(여기서 계산하지 않는다)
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
  topBar.update(state, now);
  logView.update(state);
  kpiBoard.update(state, now);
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
      kpi: state.kpi,
      suspects: [...state.suspects.keys()].sort(),
      scene: view.describe(),
    }),
  },
});
