import type { WorldState } from '../state/world';
import type { Comparison, Kpi } from '../types';
import { h } from './dom';
import { METRICS, formatDiff, formatValue, hourOf } from './kpiFormat';

const MODE_TEXT: Record<string, string> = { PARTFLOW: '부품다있소 사용', BASELINE: '기준 방식(부품다있소 없음)' };

/**
 * 실적 보드(FR-KPI-12, 13): 시뮬레이터가 보낸 실적을 그대로 보여주고, 버튼을 누르면 같은 시드·같은 가상 시각의
 * 기준 방식(BASELINE) 값과 차이를 시뮬레이터에서 받아 나란히 보여준다. 여기서는 계산하지 않는다.
 */
export class KpiBoard {
  private readonly mode = h('p', { class: 'sub' }, '시뮬레이터가 실적을 보내면 나타난다');
  private readonly values = h('dl', { class: 'kv' });
  private readonly button = h('button', { type: 'button', class: 'btn', disabled: '' }, '부품다있소 없었다면?');
  private readonly result = h('div', { 'aria-live': 'polite' });
  private shown: Kpi | null = null;

  constructor(host: HTMLElement, private readonly compare: (at: string) => Promise<Comparison>) {
    this.button.addEventListener('click', () => { void this.load(); });
    host.append(
      h('h2', null, '실적 보드'),
      this.mode,
      this.values,
      h('div', { class: 'btns' }, this.button),
      this.result,
      h('p', { class: 'note' }, '가상 시뮬레이션 기준. 실제 기업의 성과가 아니다.'),
    );
  }

  private simTime = 0;

  /** 매 프레임 부른다. 실적이 바뀌었을 때만 다시 쓴다. */
  update(state: WorldState, simTime: number): void {
    this.simTime = simTime;
    if (state.kpi === this.shown) {
      return;
    }
    this.shown = state.kpi;
    const kpi = state.kpi;
    if (!kpi) {
      this.mode.textContent = '시뮬레이터가 실적을 보내면 나타난다';
      this.values.replaceChildren();
      this.button.disabled = true;
      this.result.replaceChildren();
      return;
    }
    this.mode.textContent = `${MODE_TEXT[kpi.mode] ?? kpi.mode} · 시드 ${kpi.seed}`;
    const value: Record<string, number> = {
      revenue: kpi.revenue, lineStopHours: kpi.lineStopHours, avgInventoryValue: kpi.avgInventoryValue,
      recallCount: kpi.recallCount, profit: kpi.profit,
    };
    this.values.replaceChildren(...METRICS.flatMap((m) => [
      h('dt', null, m.label), h('dd', null, formatValue(m.kind, value[m.metric] ?? 0)),
    ]));
    this.button.disabled = false;
  }

  private async load(): Promise<void> {
    this.button.disabled = true;
    try {
      this.show(await this.compare(hourOf(this.simTime)));
    } catch (e) {
      // 리포트가 없거나 범위를 넘었으면 시뮬레이터가 준 이유를 그대로 보여준다
      this.result.replaceChildren(h('p', { class: 'note bad-text', role: 'alert' }, e instanceof Error ? e.message : String(e)));
    } finally {
      this.button.disabled = this.shown === null;
    }
  }

  private show(c: Comparison): void {
    // 패널이 좁아 표 대신 지표마다 세 줄로 쓴다: 이름, 두 값, 차이(글로)
    const rows = METRICS.flatMap((m) => {
      const d = c.diff.find((x) => x.metric === m.metric);
      if (!d) {
        return [];
      }
      const cls = d.better === 'PARTFLOW' ? 'good-text' : d.better === 'BASELINE' ? 'bad-text' : '';
      return [h('li', null,
        h('span', { class: 'cmp-name' }, m.label),
        h('span', { class: 'cmp-vals' },
          '기준 방식 ', h('b', null, formatValue(m.kind, d.baseline)), ' · 부품다있소 ', h('b', null, formatValue(m.kind, d.partflow))),
        h('span', { class: `cmp-diff ${cls}` }, formatDiff(m.kind, d.diff, d.better)))];
    });
    this.result.replaceChildren(
      h('h3', null, `${c.at.replace('T', ' ').slice(0, 16)} 기준 비교`),
      h('ul', { class: 'cmp' }, ...rows),
      h('p', { class: 'note' },
        `기준 리포트 생성일 ${c.baseline.generatedAt ?? '알 수 없음'}`,
        c.baseline.commit ? ` · 커밋 ${c.baseline.commit}` : '',
        c.baseline.orderFactor ? ` · 발주 배수 ${c.baseline.orderFactor}` : '',
        ` · 시드 ${c.seed}`),
      h('p', { class: 'note' }, '기준 방식: 주 1회 발주(지난주 사용량 × 배수), LOT 기록 없음.'),
    );
  }
}
