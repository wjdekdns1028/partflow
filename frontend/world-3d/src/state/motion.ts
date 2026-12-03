import { HOUR_MS } from './time';

/** 위치 보간(6.5). 3D 월드가 스스로 계산하는 것은 이것뿐이다. */

/** 입고 뒤 도크에서 하역하는 시간. */
export const UNLOAD_HOURS = 0.6;
/** 돌아가는 길은 오는 길의 0.8배 시간이 걸린다(빈 차). */
export const RETURN_RATIO = 0.8;
/** 차가 출구에서 주차칸까지 가는 시간. */
export const CAR_MOVE_HOURS = 1.5;

export interface TruckTimes {
  shippedAt: number;
  eta: number;
  /** GOODS_RECEIVED를 받은 가상 시각. 아직이면 null. */
  receivedAt: number | null;
}

export interface TruckPosition {
  /** 0 = 협력사, 1 = 도크. */
  progress: number;
  returning: boolean;
  /** 복귀까지 끝나 장면에서 지워도 된다. */
  done: boolean;
}

const clamp01 = (v: number): number => Math.min(1, Math.max(0, v));

/**
 * 트럭의 위치. 가는 길은 (지금 − shippedAt) / (eta − shippedAt).
 * 입고 이벤트가 오기 전에는 도크에 도착해도 그 자리에서 기다린다(지우는 것은 서버의 입고 사실이 정한다).
 */
export function truckPosition(truck: TruckTimes, now: number): TruckPosition {
  const travel = Math.max(truck.eta - truck.shippedAt, 1);
  if (truck.receivedAt === null) {
    return { progress: clamp01((now - truck.shippedAt) / travel), returning: false, done: false };
  }
  const sinceReceived = now - truck.receivedAt;
  const unload = UNLOAD_HOURS * HOUR_MS;
  if (sinceReceived < unload) {
    return { progress: 1, returning: false, done: false };
  }
  const back = (sinceReceived - unload) / (travel * RETURN_RATIO);
  return { progress: clamp01(1 - back), returning: true, done: back >= 1 };
}

/** 차의 이동 비율. 0 = 공장 출구, 1 = 주차칸. */
export function carProgress(producedAt: number, now: number): number {
  return clamp01((now - producedAt) / (CAR_MOVE_HOURS * HOUR_MS));
}
