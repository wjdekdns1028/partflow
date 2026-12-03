/** 가상 시각 다루기. 가상 시각은 시간대가 없는 문자열이라, 계산할 때는 UTC로 읽은 밀리초로 바꿔 쓴다. */

export const HOUR_MS = 3_600_000;

/** "2026-12-02T09:00:00" 또는 "2026-12-02T09:00" → 밀리초. */
export function parseSim(text: string): number {
  const ms = Date.parse(text.length === 16 ? `${text}:00Z` : `${text}Z`);
  if (Number.isNaN(ms)) {
    throw new Error(`가상 시각을 읽을 수 없습니다: ${text}`);
  }
  return ms;
}

const two = (n: number): string => String(n).padStart(2, '0');

/** 밀리초 → "12-02 09:20" (표시용). */
export function formatSim(ms: number): string {
  const d = new Date(ms);
  return `${two(d.getUTCMonth() + 1)}-${two(d.getUTCDate())} ${two(d.getUTCHours())}:${two(d.getUTCMinutes())}`;
}

/** 서버가 준 시각 문자열 → "12-02 09:20" (표시용). 없으면 "-". */
export function shortSim(text: string | null | undefined): string {
  return text ? formatSim(parseSim(text)) : '-';
}
