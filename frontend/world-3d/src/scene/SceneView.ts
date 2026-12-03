import * as THREE from 'three';
import { OrbitControls } from 'three/examples/jsm/controls/OrbitControls.js';
import { carProgress, truckPosition } from '../state/motion';
import { colorOf, hasSuspect, type WorldState } from '../state/world';
import { COLORS, DOCK, EXIT, MESH_LIMIT, SPOTS, SUPPLIER_SITES, YARD_CENTER, YARD_GATE, type Point } from './layout';
import {
  box, car, cylinder, label, ownMaterial, road, sharedMaterial, suspectIcon, truck, type CarModel, type TruckModel,
} from './parts';

export type Selection = { kind: 'factory' } | { kind: 'supplier'; code: string } | { kind: 'yard' };

interface SupplierNode {
  roof: THREE.Mesh;
  roofMaterial: THREE.MeshLambertMaterial;
  baseColor: number;
  icon: THREE.Sprite;
  label: THREE.Sprite | null;
  labelText: string;
}

interface CarNode extends CarModel {
  vin: string;
}

/**
 * 3D 장면(6.2). 상태(WorldState)와 가상 시각만 보고 그린다. 여기서 정하는 것은 위치와 색뿐이다.
 */
export class SceneView {
  private readonly renderer = new THREE.WebGLRenderer({ antialias: true });
  private readonly scene = new THREE.Scene();
  private readonly camera = new THREE.PerspectiveCamera(42, 1, 0.1, 500);
  private readonly controls: OrbitControls;
  private readonly pickable: THREE.Object3D[] = [];
  private readonly factoryMaterial = ownMaterial(COLORS.factory);
  private readonly lampMaterial = new THREE.MeshBasicMaterial({ color: COLORS.lampRunning });
  private readonly suppliers = new Map<string, SupplierNode>();
  private readonly trucks = new Map<string, TruckModel>();
  private readonly cars = new Map<number, CarNode>();
  private labelsReady = false;

  constructor(private readonly host: HTMLElement, onSelect: (selection: Selection) => void) {
    this.renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2));
    this.renderer.shadowMap.enabled = true;
    host.appendChild(this.renderer.domElement);

    this.scene.background = new THREE.Color(COLORS.sky);
    this.camera.position.set(30, 44, 48);
    this.controls = new OrbitControls(this.camera, this.renderer.domElement);
    this.controls.target.set(0, 0, -4);
    this.controls.enableDamping = true;
    this.controls.maxPolarAngle = Math.PI * 0.44;     // 카메라가 땅 아래로 가지 않는다
    this.controls.minDistance = 18;
    this.controls.maxDistance = 120;

    this.addLights();
    this.buildStatic();
    this.bindPicking(onSelect);
    new ResizeObserver(() => this.resize()).observe(host);
    this.resize();
  }

  private addLights(): void {
    this.scene.add(new THREE.HemisphereLight(0xffffff, 0x8d9b8a, 2.6));
    const sun = new THREE.DirectionalLight(0xffffff, 2.3);
    sun.position.set(30, 60, 25);
    sun.castShadow = true;
    sun.shadow.mapSize.set(2048, 2048);
    Object.assign(sun.shadow.camera, { left: -50, right: 50, top: 50, bottom: -50 });
    this.scene.add(sun);
  }

  private buildStatic(): void {
    const ground = box(this.scene, 130, 0.2, 100, sharedMaterial(COLORS.ground), 0, -0.2, -4);
    ground.castShadow = false;

    // 공장: 몸체 + 톱니 지붕 + 문(입고 도크, 출구) + 굴뚝 + 상태등
    const factory = new THREE.Group();
    this.scene.add(factory);
    const body = box(factory, 16, 5, 12, this.factoryMaterial, 0, 0, 0);
    for (let i = 0; i < 4; i++) {
      box(factory, 16, 1.2, 2.4, sharedMaterial(COLORS.roofDark), 0, 5, -4.5 + i * 3).rotation.x = 0.35;
    }
    box(factory, 4, 3, 0.4, sharedMaterial(COLORS.door), 0, 0, -6.1);
    box(factory, 4, 3, 0.4, sharedMaterial(COLORS.door), 0, 0, 6.1);
    cylinder(factory, 0.7, 0.9, 6, sharedMaterial(COLORS.road)).position.set(6, 8, 3);
    const lamp = cylinder(factory, 0.9, 0.9, 1.2, this.lampMaterial);
    lamp.castShadow = false;
    lamp.position.set(-6, 7.2, 0);
    this.makePickable(body, { kind: 'factory' });

    // 협력사 6곳과 도크까지의 도로
    for (const [code, site] of Object.entries(SUPPLIER_SITES)) {
      road(this.scene, site.pos, DOCK);
      const group = new THREE.Group();
      group.position.set(site.pos[0], 0, site.pos[1]);
      this.scene.add(group);
      const wall = box(group, 7, 3, 5, sharedMaterial(COLORS.supplierWall), 0, 0, 0);
      const roofMaterial = ownMaterial(site.color);
      const roof = box(group, 7.4, 0.8, 5.4, roofMaterial, 0, 3, 0);
      box(group, 2, 1.6, 0.3, sharedMaterial(COLORS.door), 0, 0, 2.6);
      const icon = suspectIcon();
      icon.position.set(site.pos[0] + 3.2, 6.6, site.pos[1]);
      icon.visible = false;
      this.scene.add(icon);
      this.makePickable(wall, { kind: 'supplier', code });
      this.makePickable(roof, { kind: 'supplier', code });
      this.suppliers.set(code, { roof, roofMaterial, baseColor: site.color, icon, label: null, labelText: '' });
    }

    // 출고장
    road(this.scene, EXIT, [0, 15]);
    const yard = box(this.scene, 26, 0.08, 11, sharedMaterial(COLORS.yard), YARD_CENTER[0], 0, YARD_CENTER[1]);
    yard.castShadow = false;
    this.makePickable(yard, { kind: 'yard' });
  }

  /** 글꼴이 준비된 뒤에 부른다. 그 전에 만들면 이름표가 기본 글꼴로 그려진다. */
  enableLabels(): void {
    this.labelsReady = true;
    const factory = label('다운자동차', '공장');
    factory.position.set(0, 11.5, 0);
    const yard = label('출고장');
    yard.position.set(0, 3, 26.5);
    this.scene.add(factory, yard);
  }

  private makePickable(mesh: THREE.Object3D, selection: Selection): void {
    mesh.userData.selection = selection;
    this.pickable.push(mesh);
  }

  private bindPicking(onSelect: (selection: Selection) => void): void {
    const raycaster = new THREE.Raycaster();
    const pointer = new THREE.Vector2();
    const canvas = this.renderer.domElement;
    let down: [number, number] | null = null;
    canvas.addEventListener('pointerdown', (e) => {
      down = [e.clientX, e.clientY];
    });
    canvas.addEventListener('pointerup', (e) => {
      // 드래그(회전)와 클릭(선택)을 구분한다
      if (!down || Math.hypot(e.clientX - down[0], e.clientY - down[1]) > 6) {
        return;
      }
      const rect = canvas.getBoundingClientRect();
      pointer.set(((e.clientX - rect.left) / rect.width) * 2 - 1, -((e.clientY - rect.top) / rect.height) * 2 + 1);
      raycaster.setFromCamera(pointer, this.camera);
      const hit = raycaster.intersectObjects(this.pickable, false)[0];
      if (hit) {
        onSelect(hit.object.userData.selection as Selection);
      }
    });
  }

  private resize(): void {
    const width = Math.max(this.host.clientWidth, 1);
    const height = Math.max(this.host.clientHeight, 1);
    this.renderer.setSize(width, height, false);
    this.camera.aspect = width / height;
    this.camera.updateProjectionMatrix();
  }

  /** 상태를 장면에 옮기고 한 장 그린다. simTime은 화면용 가상 시각, realNow는 깜박임에 쓰는 실제 시각(ms). */
  render(state: WorldState, simTime: number, realNow: number): void {
    this.syncFactory(state, realNow);
    this.syncSuppliers(state, realNow);
    this.syncTrucks(state, simTime);
    this.syncCars(state, simTime);
    this.controls.update();
    this.renderer.render(this.scene, this.camera);
  }

  private syncFactory(state: WorldState, realNow: number): void {
    const stopped = state.line.status === 'STOPPED';
    this.factoryMaterial.color.setHex(stopped ? COLORS.factoryStopped : COLORS.factory);
    const blinkOn = Math.floor(realNow / 400) % 2 === 1;
    this.lampMaterial.color.setHex(
      stopped ? (blinkOn ? COLORS.lampStoppedOn : COLORS.lampStoppedOff) : COLORS.lampRunning);
  }

  private syncSuppliers(state: WorldState, realNow: number): void {
    for (const [code, node] of this.suppliers) {
      const supplier = state.suppliers.get(code);
      let color = node.baseColor;
      if (supplier && supplier.blinkUntil > realNow) {
        color = Math.floor(realNow / 250) % 2 === 1 ? COLORS.alert : node.baseColor;
      } else if (supplier?.status === 'HALTED') {
        color = COLORS.supplierHalted;
      }
      node.roofMaterial.color.setHex(color);
      node.icon.visible = hasSuspect(state, code);

      if (this.labelsReady && supplier && node.labelText !== supplier.name) {
        if (node.label) {
          this.scene.remove(node.label);
          node.label.material.map?.dispose();
          node.label.material.dispose();
        }
        const site = SUPPLIER_SITES[code]!;
        node.label = label(supplier.name, code);
        node.label.position.set(site.pos[0], 6.4, site.pos[1]);
        node.labelText = supplier.name;
        this.scene.add(node.label);
      }
    }
  }

  private syncTrucks(state: WorldState, simTime: number): void {
    for (const [deliveryNo, model] of this.trucks) {
      if (!state.trucks.has(deliveryNo)) {
        this.scene.remove(model.group);
        this.trucks.delete(deliveryNo);
      }
    }
    for (const t of state.trucks.values()) {
      const site = SUPPLIER_SITES[t.supplierCode];
      if (!site) {
        continue;     // 장면에 자리가 없는 협력사
      }
      let model = this.trucks.get(t.deliveryNo);
      if (!model) {
        model = truck(site.color);
        this.trucks.set(t.deliveryNo, model);
        this.scene.add(model.group);
      }
      const position = truckPosition(t, simTime);
      const [x, z] = lerp(site.pos, DOCK, position.progress);
      model.group.position.set(x, 0, z);
      const [fromP, toP] = position.returning ? [DOCK, site.pos] : [site.pos, DOCK];
      model.group.rotation.y = Math.atan2(-(toP[1] - fromP[1]), toP[0] - fromP[0]);
      model.lateMark.visible = t.late;
    }
  }

  private syncCars(state: WorldState, simTime: number): void {
    for (const [slot, node] of this.cars) {
      if (state.cars.get(slot)?.vin !== node.vin) {
        this.scene.remove(node.group);
        this.cars.delete(slot);
      }
    }
    for (const [slot, c] of state.cars) {
      let node = this.cars.get(slot);
      if (!node) {
        node = { ...car(colorOf(c.seq)), vin: c.vin };
        this.cars.set(slot, node);
        this.scene.add(node.group);
      }
      node.ring.visible = c.recall;
      // 출구 → 출고장 입구 → 주차칸
      const spot = SPOTS[slot]!;
      const p = carProgress(c.producedAt, simTime);
      const firstLeg = p < 0.55;
      const [from, to] = firstLeg ? [EXIT, YARD_GATE] : [YARD_GATE, spot];
      const [x, z] = lerp(from, to, firstLeg ? p / 0.55 : (p - 0.55) / 0.45);
      node.group.position.set(x, 0, z);
      node.group.rotation.y = p >= 1 ? Math.PI / 2 : Math.atan2(-(to[1] - from[1]), to[0] - from[0] || 1e-6);
    }
  }

  /** 장면의 메시 수(6.2: 300개 이하). */
  meshCount(): number {
    let count = 0;
    this.scene.traverse((object) => {
      if ((object as THREE.Mesh).isMesh) {
        count++;
      }
    });
    return count;
  }

  /** 확인용 요약: 지금 장면에 무엇이 어디에 있는지. 새로고침 전후를 비교하는 데 쓴다. */
  describe(): Record<string, unknown> {
    const round = (v: number): number => Math.round(v * 100) / 100;
    return {
      meshCount: this.meshCount(),
      meshLimit: MESH_LIMIT,
      trucks: [...this.trucks.entries()]
        .map(([deliveryNo, m]) => ({
          deliveryNo, x: round(m.group.position.x), z: round(m.group.position.z), late: m.lateMark.visible,
        }))
        .sort((a, b) => a.deliveryNo.localeCompare(b.deliveryNo)),
      cars: [...this.cars.entries()]
        .map(([slot, n]) => ({
          slot, vin: n.vin, x: round(n.group.position.x), z: round(n.group.position.z), recallRing: n.ring.visible,
        }))
        .sort((a, b) => a.slot - b.slot),
      suppliers: [...this.suppliers.entries()].map(([code, n]) => ({
        code, name: n.labelText, roof: `#${n.roofMaterial.color.getHexString()}`, suspectIcon: n.icon.visible,
      })),
      factory: `#${this.factoryMaterial.color.getHexString()}`,
    };
  }
}

function lerp(from: Point, to: Point, t: number): [number, number] {
  return [from[0] + (to[0] - from[0]) * t, from[1] + (to[1] - from[1]) * t];
}
