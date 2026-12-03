import * as THREE from 'three';
import { CAR_COLORS, COLORS, type Point } from './layout';

/**
 * 장면의 부품. 모델링 파일 없이 BoxGeometry, CylinderGeometry, RingGeometry만 쓴다(6.2).
 * 같은 크기의 도형과 같은 색의 재질은 한 번만 만들어 나눠 쓴다(트럭·차가 생겼다 없어져도 쌓이지 않는다).
 */

const geometries = new Map<string, THREE.BufferGeometry>();
const materials = new Map<number, THREE.MeshLambertMaterial>();

function geometry(key: string, make: () => THREE.BufferGeometry): THREE.BufferGeometry {
  let found = geometries.get(key);
  if (!found) {
    found = make();
    geometries.set(key, found);
  }
  return found;
}

/** 나눠 쓰는 재질. 색을 바꿀 메시는 ownMaterial을 쓴다. */
export function sharedMaterial(color: number): THREE.MeshLambertMaterial {
  let found = materials.get(color);
  if (!found) {
    found = new THREE.MeshLambertMaterial({ color });
    materials.set(color, found);
  }
  return found;
}

export const ownMaterial = (color: number): THREE.MeshLambertMaterial => new THREE.MeshLambertMaterial({ color });

/** 바닥이 y에 놓이는 상자. */
export function box(
  parent: THREE.Object3D, w: number, h: number, d: number, material: THREE.Material, x: number, y: number, z: number,
): THREE.Mesh {
  const mesh = new THREE.Mesh(geometry(`box:${w}:${h}:${d}`, () => new THREE.BoxGeometry(w, h, d)), material);
  mesh.position.set(x, y + h / 2, z);
  mesh.castShadow = true;
  mesh.receiveShadow = true;
  parent.add(mesh);
  return mesh;
}

export function cylinder(
  parent: THREE.Object3D, top: number, bottom: number, height: number, material: THREE.Material,
): THREE.Mesh {
  const mesh = new THREE.Mesh(
    geometry(`cyl:${top}:${bottom}:${height}`, () => new THREE.CylinderGeometry(top, bottom, height, 12)), material);
  mesh.castShadow = true;
  parent.add(mesh);
  return mesh;
}

/** 폭 2의 회색 띠. */
export function road(parent: THREE.Object3D, from: Point, to: Point): THREE.Mesh {
  const dx = to[0] - from[0];
  const dz = to[1] - from[1];
  const mesh = box(parent, Math.hypot(dx, dz), 0.06, 2, sharedMaterial(COLORS.road), (from[0] + to[0]) / 2, 0,
    (from[1] + to[1]) / 2);
  mesh.rotation.y = -Math.atan2(dz, dx);
  mesh.castShadow = false;
  return mesh;
}

/** 이름표: 캔버스에 글자를 그려 Sprite로 띄운다(Noto Sans KR). */
export function label(text: string, sub?: string): THREE.Sprite {
  const canvas = document.createElement('canvas');
  canvas.width = 512;
  canvas.height = sub ? 168 : 112;
  const g = canvas.getContext('2d')!;
  g.fillStyle = 'rgba(255,255,255,.92)';
  g.beginPath();
  g.roundRect(4, 4, 504, canvas.height - 8, 24);
  g.fill();
  g.fillStyle = '#1c2226';
  g.font = '700 52px "Noto Sans KR", sans-serif';
  g.textAlign = 'center';
  g.textBaseline = 'middle';
  g.fillText(text, 256, sub ? 60 : 58);
  if (sub) {
    g.fillStyle = '#5a636a';
    g.font = '500 36px "Noto Sans KR", sans-serif';
    g.fillText(sub, 256, 122);
  }
  const texture = new THREE.CanvasTexture(canvas);
  texture.colorSpace = THREE.SRGBColorSpace;
  const sprite = new THREE.Sprite(new THREE.SpriteMaterial({ map: texture, depthTest: false }));
  sprite.scale.set(7, (7 * canvas.height) / 512, 1);
  sprite.renderOrder = 10;
  return sprite;
}

/** 의심 LOT이 있는 협력사 위에 띄우는 느낌표. */
export function suspectIcon(): THREE.Sprite {
  const canvas = document.createElement('canvas');
  canvas.width = 128;
  canvas.height = 128;
  const g = canvas.getContext('2d')!;
  g.fillStyle = '#f2c230';
  g.beginPath();
  g.arc(64, 64, 58, 0, Math.PI * 2);
  g.fill();
  g.lineWidth = 8;
  g.strokeStyle = '#2a2200';
  g.stroke();
  g.fillStyle = '#2a2200';
  g.font = '700 92px "Noto Sans KR", sans-serif';
  g.textAlign = 'center';
  g.textBaseline = 'middle';
  g.fillText('!', 64, 70);
  const texture = new THREE.CanvasTexture(canvas);
  texture.colorSpace = THREE.SRGBColorSpace;
  const sprite = new THREE.Sprite(new THREE.SpriteMaterial({ map: texture, depthTest: false }));
  sprite.scale.set(2.6, 2.6, 1);
  sprite.renderOrder = 11;
  return sprite;
}

export interface TruckModel {
  group: THREE.Group;
  /** 지연이면 보이는 적재함 위 주황 표시. */
  lateMark: THREE.Mesh;
}

/** 노란 캐빈 + 회색 적재함 + 협력사색 띠. 바퀴는 축 3개로 그린다(메시를 아낀다). */
export function truck(supplierColor: number): TruckModel {
  const group = new THREE.Group();
  box(group, 1.5, 1.4, 1.6, sharedMaterial(COLORS.truckCabin), 1.5, 0.3, 0);
  box(group, 2.8, 1.8, 1.7, sharedMaterial(COLORS.truckCargo), -0.7, 0.3, 0);
  box(group, 2.8, 0.25, 1.75, sharedMaterial(supplierColor), -0.7, 1.6, 0);
  for (const x of [-1.4, 0, 1.5]) {
    const axle = cylinder(group, 0.35, 0.35, 1.9, sharedMaterial(COLORS.wheel));
    axle.rotation.x = Math.PI / 2;
    axle.position.set(x, 0.35, 0);
  }
  const lateMark = box(group, 1.2, 0.5, 1.2, sharedMaterial(COLORS.truckLate), -0.7, 2.1, 0);
  lateMark.castShadow = false;
  return { group, lateMark };
}

export interface CarModel {
  group: THREE.Group;
  /** 리콜 대상이면 보이는 빨간 원. */
  ring: THREE.Mesh;
}

const ringMaterial = new THREE.MeshBasicMaterial({ color: COLORS.alert, side: THREE.DoubleSide });

/** 박스 2개 + 바퀴 4개. 색은 6종 중 하나다. */
export function car(colorIndex: number): CarModel {
  const group = new THREE.Group();
  box(group, 2.6, 0.75, 1.3, sharedMaterial(CAR_COLORS[colorIndex % CAR_COLORS.length]!), 0, 0.25, 0);
  box(group, 1.4, 0.6, 1.15, sharedMaterial(COLORS.carGlass), -0.15, 1, 0);
  for (const x of [-0.85, 0.85]) {
    for (const z of [-0.6, 0.6]) {
      const wheel = cylinder(group, 0.3, 0.3, 0.2, sharedMaterial(COLORS.wheel));
      wheel.rotation.x = Math.PI / 2;
      wheel.position.set(x, 0.3, z);
    }
  }
  const ring = new THREE.Mesh(geometry('ring', () => new THREE.RingGeometry(1.6, 2, 28)), ringMaterial);
  ring.rotation.x = -Math.PI / 2;
  ring.position.y = 0.1;
  group.add(ring);
  return { group, ring };
}
