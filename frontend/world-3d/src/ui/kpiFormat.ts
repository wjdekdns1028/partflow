/**
 * 실적 보드의 표시 형식(FR-KPI-12, 13). 받은 숫자의 단위만 바꿔 적는다. 차이와 유리한 쪽은 계산하지 않고
 * 시뮬레이터가 준 값(diff, better)을 그대로 쓴다.
 */

export type MetricKind = 'won' | 'hours' | 'cars';

export const METRICS: { metric: string; label: string; kind: MetricKind }[] = [
  { metric: 'revenue', label: '누적 매출', kind: 'won' },
  { metric: 'lineStopHours', label: '라인 정지', kind: 'hours' },
  { metric: 'avgInventoryValue', label: '평균 재고 금액', kind: 'won' },
  { metric: 'recallCount', label: '리콜 대상', kind: 'cars' },
  { metric: 'profit', label: '이익 기여', kind: 'won' },
];

/** 원 → "12.16억 원". 1억 미만은 "4,700만 원". */
export function formatWon(value: number): string {
  const abs = Math.abs(value);
  const sign = value < 0 ? '-' : '';
  if (abs >= 1e8) {
    return `${sign}${(abs / 1e8).toFixed(2)}억 원`;
  }
  return `${sign}${Math.round(abs / 1e4).toLocaleString('ko-KR')}만 원`;
}

export function formatValue(kind: MetricKind, value: number): string {
  switch (kind) {
    case 'won':
      return formatWon(value);
    case 'hours':
      return `${value.toFixed(1)}시간`;
    case 'cars':
      return `${Math.round(value).toLocaleString('ko-KR')}대`;
  }
}

const BETTER_TEXT: Record<string, string> = {
  PARTFLOW: '부품다있소 유리',
  BASELINE: '기준 방식 유리',
  SAME: '같음',
};

/** "+1.20억 원, 부품다있소 유리"처럼 색 없이도 읽히게 글로 쓴다. */
export function formatDiff(kind: MetricKind, diff: number, better: string): string {
  const text = BETTER_TEXT[better] ?? better;
  if (better === 'SAME') {
    return text;
  }
  return `${diff > 0 ? '+' : ''}${formatValue(kind, diff)}, ${text}`;
}

/** 가상 시각(ms) → 시뮬레이터에 보낼 "2026-12-02T09:00:00"(정각으로 내림). */
export function hourOf(simTime: number): string {
  return new Date(Math.floor(simTime / 3_600_000) * 3_600_000).toISOString().slice(0, 19);
}
