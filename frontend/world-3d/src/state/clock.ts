import { HOUR_MS } from './time';

/** 마지막으로 받은 시계(CLOCK 이벤트나 스냅샷). receivedAt은 받은 실제 시각(ms)이다. */
export interface ClockBase {
  simTime: number;
  speed: number;
  receivedAt: number;
}

/**
 * 화면에 쓸 가상 시각(6.1) = 마지막 CLOCK의 가상 시각 + (경과 실제 초 × 배속)시간.
 * 더하는 값은 1시간을 넘지 않는다: 스텝이 밀려 다음 CLOCK이 늦어도 서버를 앞질렀다가 되돌아오지 않는다.
 * 배속 0이면 더하지 않으므로 멈춘다.
 */
export function simNow(clock: ClockBase, realNow: number): number {
  const elapsedSec = Math.max(0, realNow - clock.receivedAt) / 1000;
  return clock.simTime + Math.min(elapsedSec * clock.speed * HOUR_MS, HOUR_MS);
}
