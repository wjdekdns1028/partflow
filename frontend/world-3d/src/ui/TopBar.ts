import { formatSim } from '../state/time';
import type { WorldState } from '../state/world';
import { h } from './dom';
import { isBadLine, lineLabel } from './labels';

const SPEEDS = [0, 1, 5, 20];
const ERROR_MS = 5000;

/** 상단 바(6.3): 가상 시각, 배속 버튼, 생산 누계, 라인 상태. 배속은 시뮬레이터에 부탁만 한다. */
export class TopBar {
  private readonly time = h('b', null, '--');
  private readonly produced = h('b', null, '0');
  private readonly line = h('b', null, '-');
  private readonly error = h('span', { class: 'pill err', role: 'alert', hidden: '' });
  private readonly buttons = new Map<number, HTMLButtonElement>();
  private errorTimer: number | undefined;
  private shown = { time: '', produced: -1, line: '', speed: -1 };

  constructor(host: HTMLElement, onSpeed: (speed: number) => Promise<void>) {
    const seg = h('span', { class: 'seg', role: 'group', 'aria-label': '배속' });
    for (const speed of SPEEDS) {
      const button = h('button', { type: 'button', 'aria-pressed': 'false' }, speed === 0 ? '정지' : `×${speed}`);
      button.addEventListener('click', () => {
        onSpeed(speed).catch((e: unknown) => this.showError(e));
      });
      this.buttons.set(speed, button);
      seg.append(button);
    }
    host.append(
      h('span', { class: 'pill' }, '가상 시각 ', this.time),
      seg,
      h('span', { class: 'pill' }, '생산 누계 ', this.produced, '대'),
      h('span', { class: 'pill' }, '라인 ', this.line),
      this.error,
    );
  }

  /** 매 프레임 부른다. 값이 바뀐 것만 다시 쓴다. */
  update(state: WorldState, simTime: number): void {
    const time = state.ready ? formatSim(simTime) : '--';
    if (time !== this.shown.time) {
      this.time.textContent = this.shown.time = time;
    }
    if (state.producedTotal !== this.shown.produced) {
      this.shown.produced = state.producedTotal;
      this.produced.textContent = String(state.producedTotal);
    }
    const line = state.line.reason ? `${lineLabel(state.line.status)} · ${state.line.reason}` : lineLabel(state.line.status);
    if (line !== this.shown.line) {
      this.line.textContent = this.shown.line = line;
      this.line.className = isBadLine(state.line.status) ? 'chip-bad' : 'chip-ok';
    }
    if (state.clock.speed !== this.shown.speed) {
      this.shown.speed = state.clock.speed;
      for (const [speed, button] of this.buttons) {
        const on = state.ready && speed === state.clock.speed;
        button.classList.toggle('on', on);
        button.setAttribute('aria-pressed', String(on));
      }
    }
  }

  /** 시뮬레이터에 부탁한 일이 실패했을 때 잠깐 보여준다. */
  showError(e: unknown): void {
    this.error.textContent = e instanceof Error ? e.message : String(e);
    this.error.hidden = false;
    window.clearTimeout(this.errorTimer);
    this.errorTimer = window.setTimeout(() => { this.error.hidden = true; }, ERROR_MS);
  }
}
