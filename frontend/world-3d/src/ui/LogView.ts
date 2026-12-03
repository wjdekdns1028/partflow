import { formatSim } from '../state/time';
import type { WorldState } from '../state/world';
import { h } from './dom';

/** 이벤트 로그(6.3): 최근 20개, `가상시각 TYPE {payload 요약}`. */
export class LogView {
  private version = -1;

  constructor(private readonly host: HTMLElement) {}

  update(state: WorldState): void {
    if (state.version === this.version) {
      return;
    }
    this.version = state.version;
    this.host.replaceChildren(...state.log.map((entry) =>
      h('li', entry.level === 'info' ? null : { class: entry.level },
        h('span', { class: 'tm' }, formatSim(entry.simTime)), ' ',
        h('span', { class: 'ty' }, entry.type), ' ', entry.summary),
    ));
    if (state.log.length === 0) {
      this.host.append(h('li', null, '아직 받은 이벤트가 없습니다'));
    }
  }
}
