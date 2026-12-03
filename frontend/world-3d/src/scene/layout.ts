/** 장면의 자리와 색(6.2). 어디에 무엇을 그릴지만 정한다. 업무 값은 없다. */

export type Point = readonly [x: number, z: number];

export const DOCK: Point = [0, -6];
export const EXIT: Point = [0, 6];
/** 출구에서 주차칸으로 꺾이는 지점. */
export const YARD_GATE: Point = [0, 14];
export const YARD_CENTER: Point = [0, 20];

/** 협력사의 위치(5.2 표)와 지붕 색. 이름과 상태는 서버가 준다. */
export const SUPPLIER_SITES: Readonly<Record<string, { pos: Point; color: number }>> = {
  'SUP-01': { pos: [-28, -18], color: 0xc9573a },
  'SUP-02': { pos: [-17, -27], color: 0x7a5aa6 },
  'SUP-03': { pos: [-6, -32], color: 0x4f8a5b },
  'SUP-04': { pos: [6, -32], color: 0xd08b2c },
  'SUP-05': { pos: [17, -27], color: 0x3b4046 },
  'SUP-06': { pos: [28, -18], color: 0x2a7f86 },
};

/** 주차칸 7×3 = 21칸. 번호는 앞줄 왼쪽부터다. */
export const SPOTS: readonly Point[] = Array.from({ length: 21 }, (_, i): Point => {
  const row = Math.floor(i / 7);
  const col = i % 7;
  return [-10.5 + col * 3.5, 16.6 + row * 3.4];
});

/** 차 색 6종. seq % 6으로 고른다. */
export const CAR_COLORS: readonly number[] = [0xf4f5f1, 0x1c2226, 0x9aa3a8, 0x2f5d7c, 0x8a2f26, 0x5c6b4f];

export const COLORS = {
  sky: 0xe6ebe3,
  ground: 0xd5dccd,
  road: 0x9aa3a8,
  factory: 0x2f5d7c,
  factoryStopped: 0x7d4a46,
  roofDark: 0x1c2226,
  door: 0x15191c,
  lampRunning: 0x4fd07f,
  lampStoppedOn: 0xe0402c,
  lampStoppedOff: 0x7a1d14,
  supplierWall: 0xf4f5f1,
  supplierHalted: 0x8a8f92,
  alert: 0xe0402c,
  yard: 0xb9c0bb,
  truckCabin: 0xf2c230,
  truckCargo: 0xdfe3e1,
  truckLate: 0xf08a24,
  wheel: 0x222222,
  carGlass: 0x2b3a44,
} as const;

/** 메시 상한(6.2). */
export const MESH_LIMIT = 300;
