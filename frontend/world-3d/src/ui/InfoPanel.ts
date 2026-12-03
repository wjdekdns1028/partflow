import { api } from '../net/api';
import type { Selection } from '../scene/SceneView';
import { shortSim } from '../state/time';
import type { FactoryPanel, RecallPage, SupplierPanel } from '../types';
import { h, table } from './dom';
import { isBadLine, isBadSupplier, lineLabel, supplierLabel } from './labels';

export interface PanelActions {
  haltSupplier: (supplierCode: string) => Promise<void>;
  recallNotice: (supplierCode: string, lotNo: string) => Promise<void>;
  onError: (e: unknown) => void;
}

const REFRESH_MS = 1000;

/**
 * 오른쪽 패널(6.3). 건물을 누르면 부품다있소 조회 API를 불러 받은 값을 그대로 보여준다.
 * 재고, 차 몇 대분, 지연 횟수 같은 값은 모두 서버가 계산해 준 것이다.
 */
export class InfoPanel {
  private selection: Selection = { kind: 'factory' };
  private request = 0;
  private timer: number | undefined;
  private lastLoad = 0;

  constructor(private readonly host: HTMLElement, private readonly actions: PanelActions) {
    this.host.replaceChildren(h('p', { class: 'sub' }, '불러오는 중…'));
  }

  select(selection: Selection): void {
    this.selection = selection;
    this.host.replaceChildren(h('p', { class: 'sub' }, '불러오는 중…'));
    void this.load();
  }

  /** 이벤트가 왔을 때 부른다. 열린 패널을 다시 불러오되 1초에 한 번을 넘지 않는다. */
  refreshSoon(): void {
    if (this.timer !== undefined) {
      return;
    }
    const wait = Math.max(0, REFRESH_MS - (performance.now() - this.lastLoad));
    this.timer = window.setTimeout(() => {
      this.timer = undefined;
      void this.load();
    }, wait);
  }

  private async load(): Promise<void> {
    const mine = ++this.request;
    const selection = this.selection;
    this.lastLoad = performance.now();
    try {
      const content =
        selection.kind === 'factory' ? this.factory(await api.factory())
        : selection.kind === 'supplier' ? this.supplier(await api.supplier(selection.code))
        : this.yard(await api.recalls());
      if (mine === this.request) {
        this.host.replaceChildren(...content);
      }
    } catch {
      if (mine === this.request) {
        this.host.replaceChildren(
          h('h2', null, '정보를 불러오지 못했습니다'),
          h('p', { class: 'sub' }, '부품다있소에 연결되면 다시 불러옵니다.'),
        );
      }
    }
  }

  private factory(data: FactoryPanel): Node[] {
    const line = data.line;
    return [
      h('h2', null, '다운자동차 공장'),
      h('p', { class: 'sub' },
        '라인 ', h('span', isBadLine(line.status) ? { class: 'bad-text' } : null, lineLabel(line.status)),
        line.reason ? ` · ${line.reason}` : '', ` · ${shortSim(line.changedAt)}부터`),
      h('h3', null, '품목별 재고'),
      table(['품목', '현재고', '차 몇 대분'],
        data.items.map((i) => [`${i.itemCode} ${i.name}`, i.onHandQty, i.vehiclesCovered ?? '-']), [1, 2]),
      h('h3', null, `열린 발주 ${data.openOrders.length}건`),
      data.openOrders.length === 0
        ? h('p', { class: 'note' }, '열린 발주가 없습니다.')
        : table(['발주', '협력사', '품목', '입고/수량', '필요일'],
          data.openOrders.map((o) => [
            o.poNo, o.supplierCode, o.itemCode, `${o.receivedQty}/${o.qty}`,
            h('span', o.late ? { class: 'bad-text' } : null, shortSim(o.needBy) + (o.late ? ' 지연' : '')),
          ]), [3]),
    ];
  }

  private supplier(data: SupplierPanel): Node[] {
    const latest = data.recentLots[0];
    const recall = h('button', { type: 'button', class: 'btn pri' }, '불량 통보');
    const halt = h('button', { type: 'button', class: 'btn' }, '24시간 공급 중단');
    recall.disabled = latest === undefined;
    const run = (button: HTMLButtonElement, action: () => Promise<void>): void => {
      button.addEventListener('click', () => {
        button.disabled = true;
        action().catch(this.actions.onError).finally(() => this.refreshSoon());
      });
    };
    if (latest !== undefined) {
      run(recall, () => this.actions.recallNotice(data.code, latest.lotNo));
    }
    run(halt, () => this.actions.haltSupplier(data.code));
    return [
      h('h2', null, data.name),
      h('p', { class: 'sub' }, `${data.code} · `,
        h('span', isBadSupplier(data.status) ? { class: 'bad-text' } : null, supplierLabel(data.status))),
      h('dl', { class: 'kv' },
        h('dt', null, '납품 횟수'), h('dd', null, `${data.deliveryCount}회`),
        h('dt', null, '지연 횟수'), h('dd', null, `${data.lateCount}회`)),
      h('h3', null, '최근 LOT'),
      data.recentLots.length === 0
        ? h('p', { class: 'note' }, '입고된 LOT이 없습니다.')
        : table(['LOT', '품목', '남음/입고', '상태', '입고'],
          data.recentLots.map((l) => [l.lotNo, l.itemCode, `${l.remainingQty}/${l.receivedQty}`, l.status, shortSim(l.receivedAt)]), [2]),
      h('h3', null, '통보'),
      data.notices.length === 0
        ? h('p', { class: 'note' }, '받은 통보가 없습니다.')
        : table(['종류', '기간', '내용'],
          data.notices.map((n) => [n.type, `${shortSim(n.fromAt)} ~ ${shortSim(n.toAt)}`, n.message ?? '-'])),
      h('div', { class: 'btns' }, recall, halt),
      h('p', { class: 'note' },
        latest === undefined ? '통보할 LOT이 없습니다.' : `불량 통보는 ${latest.lotNo}을(를) 시뮬레이터에 보냅니다.`),
    ];
  }

  private yard(data: RecallPage): Node[] {
    const nodes: (Node | null)[] = [
      h('h2', null, '출고장'),
      h('p', { class: 'sub' }, `리콜 대상 ${data.totalElements}대`),
      data.content.length === 0
        ? h('p', { class: 'note' }, '리콜 대상 차량이 없습니다.')
        : table(['차대번호', '사양', '생산', 'LOT'],
          data.content.map((v) => [v.vin, v.specCode, shortSim(v.producedAt),
            h('span', null, ...v.lotNos.map((lot) => h('span', { class: 'tag bad' }, lot)))])),
      data.totalElements > data.content.length
        ? h('p', { class: 'note' }, `최근 ${data.content.length}대만 보여줍니다.`) : null,
    ];
    return nodes.filter((n): n is Node => n !== null);
  }
}
