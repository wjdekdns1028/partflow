# 부품다있소 요구사항 명세서

Nov 28, 2026 · @daun

## 1. 개요

부품다있소는 가상 자동차 회사 **다운자동차**의 부품 흐름(부품 목록 → 필요량 계산 → 발주·입고 → 생산 → 불량 추적 → 본사 ERP 전송)을 관리하는 백엔드 시스템이다. 실제 회사 데이터 대신 **시뮬레이터**가 딜러·협력사·생산 라인·정비소 역할을 맡아 부품다있소 API를 호출하고, **3D 월드**가 부품다있소가 보내는 이벤트를 받아 화면에 그린다.

코드에서는 영문 코드명 `partflow`를 그대로 쓴다(패키지 `com.daun.partflow`, DB 스키마, 설정 키 `partflow.*`, 지표 이름, 비교 모드 이름 `PARTFLOW`). 화면과 문서에 보이는 서비스명만 **부품다있소**다.

### 목표

- 대기업 ERP·제조 IT 직무용 포트폴리오: BOM, MRP, LOT 추적, ERP 연계를 직접 구현한다.
- 기술 포인트를 숫자로 증명한다: 배치 처리 시간, 재고 동시성 정합성, 연계 재시도·멱등성, 추적 API 응답 시간.
- 3D 월드는 시연용 화면이다. 업무 로직은 하나도 넣지 않는다.

### 범위

| 구성 | 포함 | 제외 |
| --- | --- | --- |
| 부품다있소 API | 품목·BOM, MRP 배치, 발주·납품·입고, 생산 투입, LOT 추적, 품질, Outbox 연계, WebSocket 이벤트 | 회계, 인사, 판매 관리, 세부 권한(MVP는 인증 없음, 확장에서 JWT) |
| 시뮬레이터 | 가상 시계, 딜러 주문, 협력사 6곳, 물류, 생산 라인, 정비소, 랜덤 사건 | 실제 도로 경로 계산, 가격 협상 |
| 가상 ERP | 전표 수신 API, 멱등 처리, 장애 주입 | 실제 회계 처리 |
| 3D 월드 | 로우폴리 기본 도형, 이벤트 기반 표시, 클릭 정보 패널, 배속 버튼 | 아바타, 멀티플레이, 물리 엔진, 직접 만든 3D 모델 |

### 용어

| 용어 | 뜻 | 코드 이름 |
| --- | --- | --- |
| BOM | 품목별 하위 부품과 개당 수량 | `Bom` |
| 정전개 / 역전개 | 상위 → 하위로 펼치기 / 하위 부품이 쓰이는 상위 품목 찾기 | `explode` / `implode` |
| LLC | 품목이 BOM에 나타나는 가장 깊은 레벨 | `lowLevelCode` |
| MRP | 생산계획을 BOM으로 펼쳐 부품별 주문량·주문 시각을 계산 | `MrpRun` |
| 총소요 / 순소요 | 필요한 양 / 재고·입고예정을 빼고 더 사야 할 양 | `grossReq` / `netReq` |
| 안전재고 | 항상 남겨두는 최소 재고 | `safetyStock` |
| 리드타임 | 발주부터 입고까지 걸리는 시간(가상 시간) | `leadTimeHours` |
| LOT | 함께 입고된 부품 묶음 번호 | `Lot` |
| VIN | 차대번호 | `Vehicle.vin` |
| Outbox | 외부 전송 전에 업무 데이터와 같은 트랜잭션으로 저장하는 전송 대기 표 | `InterfaceOutbox` |
| 멱등키 | 같은 요청을 두 번 받아도 한 번만 처리하게 하는 키 | `idempotencyKey` |
| 업무 시각 | 시뮬레이터가 알려준 가상 시각. 모든 업무 날짜는 이 값을 쓴다 | `BusinessClock` |

## 2. 시스템 구성

앱은 4개다. 중심은 부품다있소 API이고, 나머지는 부품다있소를 현실처럼 쓰거나(시뮬레이터) 받거나(가상 ERP) 보여주는(3D 월드) 역할이다.

```text
시뮬레이터     ──(REST)──────────▶ 부품다있소 API
부품다있소 API ──(전표)──────────▶ 가상 ERP
부품다있소 API ──(STOMP)─────────▶ 3D 월드
3D 월드        ──(배속·사건 제어)─▶ 시뮬레이터
부품다있소 API ──▶ MySQL(스키마 partflow)
가상 ERP       ──▶ MySQL(스키마 erp)
```

시뮬레이터와 가상 ERP는 부품다있소의 외부 시스템이다. 부품다있소는 상대가 가상인지 실제인지 모르게 만든다.

### 2.1 앱별 역할

| 앱 | 포트 | 역할 | 저장소 |
| --- | --: | --- | --- |
| 부품다있소 API | 8080 | 업무 로직 전부, REST·STOMP 제공, Outbox Relay | MySQL `partflow` |
| 시뮬레이터 | 8081 | 가상 시계, 딜러·협력사·물류·라인·정비소 에이전트, 랜덤 사건 | 메모리 |
| 가상 ERP | 8082 | 전표 수신, 멱등 처리, 장애 주입 | MySQL `erp` |
| 3D 월드 | 5173 | 스냅샷 + 이벤트로 장면 표시, 시뮬레이터 제어 버튼 | 없음 |

MySQL은 인스턴스 1개에 스키마 2개(`partflow`, `erp`)를 두고, 계정도 스키마별로 따로 둔다.

### 2.2 기술 스택

| 구분 | 선택 | 비고 |
| --- | --- | --- |
| 언어·프레임워크 | Java 21, Spring Boot 3.x | Gradle Kotlin DSL 멀티 모듈 |
| 영속성 | Spring Data JPA + MyBatis | JPA는 마스터·단건, MyBatis는 재귀 전개·집계·추적 |
| 배치 | Spring Batch 5 | MRP |
| DB·마이그레이션 | MySQL 8.0, Flyway | `WITH RECURSIVE` 사용 |
| 실시간 | Spring WebSocket(STOMP), `@stomp/stompjs` | 단순 브로커(메모리) |
| 외부 호출 | Spring `RestClient` | 타임아웃 명시 |
| 문서 | springdoc-openapi | `/swagger-ui.html` |
| 테스트 | JUnit 5, AssertJ, Testcontainers, Awaitility |  |
| 관측·부하 | Micrometer, Prometheus, Grafana, k6 |  |
| 프런트 | Vite, TypeScript, Three.js | 빌드 결과는 nginx로 서빙 |
| 실행·배포 | Docker Compose, GitHub Actions |  |

라이브러리 버전은 프로젝트를 만들 때의 최신 안정 버전으로 고정한다.

### 2.3 저장소 구조

```text
partflow/
├─ apps/
│  ├─ partflow-api/        # Spring Boot, 8080
│  ├─ simulator/           # Spring Boot, 8081
│  └─ mock-erp/            # Spring Boot, 8082
├─ frontend/world-3d/      # Vite + TS + Three.js, 5173
├─ tools/datagen/          # 대량 데이터 생성 CLI
├─ perf/                   # k6 스크립트
├─ infra/                  # docker-compose.yml, mysql/init/, prometheus.yml, grafana/
├─ compose.yaml            # 루트에서 `docker compose up`. infra/docker-compose.yml을 include
├─ gradle/libs.versions.toml   # 라이브러리 버전 고정
├─ docs/
│  ├─ requirements.md      # 이 문서
│  ├─ decisions-01.md      # 결정 기록(이 문서에 반영 완료)
│  └─ prototype/world-3d-prototype.html   # 3D 프로토타입(M8에서 frontend/world-3d로 옮겼다)
└─ CLAUDE.md
```

저장소 루트는 `새싹/partflow/`다. 폴더와 앱은 처음부터 다 만들지 않고 해당 마일스톤에서 추가한다(M0: `apps/` 뼈대 3개와 `infra/`, M8: `frontend/`, M9: `tools/`, `perf/`). GitHub에는 개인 계정의 공개 저장소로 올린다.

앱 사이 공유 코드는 두지 않는다. 시뮬레이터는 부품다있소 API의 요청·응답 DTO를 자기 모듈에 따로 정의해, 실제 외부 시스템처럼 API 계약에만 의존한다.

## 3. 데이터 모델

부품다있소는 MySQL 8 `partflow` 스키마 하나를 쓰고, Flyway로 관리한다. 모든 업무 시각 컬럼(`*_at`, `due_*`, `order_by`)은 가상 시각이고, `created_at`·`updated_at`만 실제 시각이다. 수량은 모두 개(EA) 단위 정수다.

### 3.1 DDL

```sql
-- 마스터
CREATE TABLE supplier (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  supplier_code VARCHAR(20) NOT NULL UNIQUE,      -- SUP-01
  name VARCHAR(50) NOT NULL,
  status ENUM('ACTIVE','HALTED') NOT NULL DEFAULT 'ACTIVE',
  created_at DATETIME(3) NOT NULL, updated_at DATETIME(3) NOT NULL
);
CREATE TABLE item (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  item_code VARCHAR(30) NOT NULL UNIQUE,          -- V-DA1, A-SEAT, P-MTR
  short_code VARCHAR(5) NOT NULL,                  -- LOT 번호용: MTR
  name VARCHAR(100) NOT NULL,
  item_type ENUM('FG','ASSY','PART') NOT NULL,
  procurement_type ENUM('MAKE','BUY') NOT NULL,
  lead_time_hours INT NOT NULL DEFAULT 0,
  safety_stock INT NOT NULL DEFAULT 0,
  lot_size INT NOT NULL DEFAULT 1,                 -- 발주 단위
  low_level_code INT NOT NULL DEFAULT 0,
  default_supplier_id BIGINT NULL,
  active BOOLEAN NOT NULL DEFAULT TRUE,
  created_at DATETIME(3) NOT NULL, updated_at DATETIME(3) NOT NULL,
  CONSTRAINT fk_item_supplier FOREIGN KEY (default_supplier_id) REFERENCES supplier(id)
);
CREATE TABLE item_supplier (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  item_id BIGINT NOT NULL, supplier_id BIGINT NOT NULL,
  unit_price DECIMAL(12,2) NOT NULL,
  priority INT NOT NULL DEFAULT 1,
  UNIQUE KEY uk_item_supplier (item_id, supplier_id)
);
CREATE TABLE spec (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  spec_code VARCHAR(30) NOT NULL UNIQUE,          -- DA1-STD, DA1-PRM
  fg_item_id BIGINT NOT NULL,
  name VARCHAR(50) NOT NULL
);
CREATE TABLE spec_option (
  spec_id BIGINT NOT NULL, option_code VARCHAR(20) NOT NULL,   -- FABRIC, LEATHER
  PRIMARY KEY (spec_id, option_code)
);
CREATE TABLE bom (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  parent_item_id BIGINT NOT NULL, child_item_id BIGINT NOT NULL,
  qty_per INT NOT NULL,
  option_code VARCHAR(20) NULL,                    -- NULL = 공통
  valid_from DATE NOT NULL, valid_to DATE NOT NULL DEFAULT '9999-12-31',
  KEY idx_bom_parent (parent_item_id, valid_from),
  KEY idx_bom_child (child_item_id)
);

-- 재고·LOT
CREATE TABLE inventory (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  item_id BIGINT NOT NULL UNIQUE,                  -- 창고 1곳(MVP)
  on_hand_qty INT NOT NULL DEFAULT 0,
  version BIGINT NOT NULL DEFAULT 0,               -- 낙관적 락 전략용(기본은 비관적 락, 3.2)
  CONSTRAINT ck_inv_nonneg CHECK (on_hand_qty >= 0)
);
CREATE TABLE lot (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  lot_no VARCHAR(30) NOT NULL UNIQUE,             -- MTR-261205-001
  item_id BIGINT NOT NULL, supplier_id BIGINT NULL, goods_receipt_id BIGINT NULL,
  received_qty INT NOT NULL, remaining_qty INT NOT NULL,
  status ENUM('AVAILABLE','DEPLETED','QUARANTINED') NOT NULL,
  received_at DATETIME NOT NULL,
  KEY idx_lot_fifo (item_id, status, received_at, id)
);
CREATE TABLE inventory_tx (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  item_id BIGINT NOT NULL, lot_id BIGINT NULL,
  tx_type ENUM('GR','ISSUE','ADJUST') NOT NULL,
  qty INT NOT NULL,                                -- 입고 +, 출고 -
  ref_type VARCHAR(20) NOT NULL, ref_id BIGINT NOT NULL,
  business_at DATETIME NOT NULL, created_at DATETIME(3) NOT NULL,
  KEY idx_tx_item_time (item_id, business_at)
);

-- 계획·MRP
CREATE TABLE production_plan (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  plan_no VARCHAR(30) NOT NULL UNIQUE,
  spec_id BIGINT NOT NULL,
  qty INT NOT NULL, produced_qty INT NOT NULL DEFAULT 0,
  due_at DATETIME NOT NULL,
  status ENUM('OPEN','IN_PROGRESS','DONE','CANCELED') NOT NULL,
  created_at DATETIME(3) NOT NULL,
  KEY idx_plan_open (status, due_at)
);
CREATE TABLE mrp_run (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  run_no VARCHAR(30) NOT NULL UNIQUE,
  base_at DATETIME NOT NULL, horizon_hours INT NOT NULL,
  status ENUM('RUNNING','COMPLETED','FAILED') NOT NULL,
  planned_order_count INT NULL, duration_ms BIGINT NULL,
  started_at DATETIME(3) NOT NULL, finished_at DATETIME(3) NULL
);
CREATE TABLE mrp_result (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  mrp_run_id BIGINT NOT NULL, item_id BIGINT NOT NULL,
  low_level_code INT NOT NULL,
  gross_req INT NOT NULL, on_hand INT NOT NULL, scheduled_receipt INT NOT NULL,
  safety_stock INT NOT NULL, net_req INT NOT NULL, planned_qty INT NOT NULL,
  need_by DATETIME NULL, order_by DATETIME NULL, late BOOLEAN NOT NULL DEFAULT FALSE,
  UNIQUE KEY uk_result (mrp_run_id, item_id)
);

-- 구매·물류
CREATE TABLE purchase_order (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  po_no VARCHAR(30) NOT NULL UNIQUE,              -- PO-261205-0001
  supplier_id BIGINT NOT NULL, item_id BIGINT NOT NULL,
  qty INT NOT NULL, received_qty INT NOT NULL DEFAULT 0,
  unit_price DECIMAL(12,2) NOT NULL,
  status ENUM('CREATED','SENT','ACKED','SHIPPED','PARTIAL','RECEIVED','CANCELED') NOT NULL,
  mrp_run_id BIGINT NULL,
  urgent BOOLEAN NOT NULL DEFAULT FALSE,           -- 긴급 발주(수동 발주에서 지정)
  late BOOLEAN NOT NULL DEFAULT FALSE,             -- order_by가 이미 지난 발주
  order_by DATETIME NOT NULL, need_by DATETIME NOT NULL,
  version BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL,
  KEY idx_po_supplier_status (supplier_id, status),
  KEY idx_po_item_status (item_id, status)
);
CREATE TABLE delivery (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  delivery_no VARCHAR(30) NOT NULL UNIQUE,        -- 협력사가 부여, 멱등키
  po_id BIGINT NOT NULL, qty INT NOT NULL,
  shipped_at DATETIME NOT NULL, eta DATETIME NOT NULL,
  status ENUM('IN_TRANSIT','ARRIVED') NOT NULL
);
CREATE TABLE goods_receipt (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  gr_no VARCHAR(30) NOT NULL UNIQUE,
  delivery_id BIGINT NOT NULL UNIQUE,              -- 한 납품에 입고 한 번
  po_id BIGINT NOT NULL,
  pass_qty INT NOT NULL, fail_qty INT NOT NULL,
  lot_id BIGINT NULL,
  received_at DATETIME NOT NULL
);

-- 생산·추적·품질
CREATE TABLE vehicle (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  vin VARCHAR(20) NOT NULL UNIQUE,                -- KDA1S000123
  spec_id BIGINT NOT NULL, production_plan_id BIGINT NOT NULL,
  produced_at DATETIME NOT NULL,
  KEY idx_vehicle_time (produced_at)
);
CREATE TABLE lot_consumption (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  vehicle_id BIGINT NOT NULL, lot_id BIGINT NOT NULL, item_id BIGINT NOT NULL,
  qty INT NOT NULL,
  KEY idx_lc_lot (lot_id, vehicle_id),
  KEY idx_lc_vehicle (vehicle_id)
);
CREATE TABLE line_status (
  id TINYINT PRIMARY KEY,                          -- 항상 1행
  status ENUM('RUNNING','STOPPED') NOT NULL,
  reason VARCHAR(200) NULL, changed_at DATETIME NOT NULL
);
CREATE TABLE quality_issue (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  issue_no VARCHAR(30) NOT NULL UNIQUE,
  lot_id BIGINT NOT NULL,
  source ENUM('INSPECTION','SERVICE_CLAIM','SUPPLIER_NOTICE','LINE') NOT NULL,
  description VARCHAR(500) NOT NULL,
  status ENUM('OPEN','CLOSED') NOT NULL,
  disposition ENUM('SCRAP','RELEASE') NULL,        -- 종료 시 처분
  reported_at DATETIME NOT NULL, closed_at DATETIME NULL,
  KEY idx_qi_lot (lot_id)
);
CREATE TABLE service_claim (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  vehicle_id BIGINT NOT NULL, item_id BIGINT NOT NULL, lot_id BIGINT NULL,
  symptom VARCHAR(200) NOT NULL, claimed_at DATETIME NOT NULL,
  KEY idx_claim_lot_time (lot_id, claimed_at)
);
CREATE TABLE supplier_notice (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  supplier_id BIGINT NOT NULL,
  notice_type ENUM('HALT','DELAY','RESUME') NOT NULL,
  message VARCHAR(200) NULL,
  from_at DATETIME NOT NULL, to_at DATETIME NULL
);

-- 연계·시계
CREATE TABLE interface_outbox (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  event_type ENUM('PURCHASE_ORDER','PURCHASE_ORDER_CANCEL','GOODS_RECEIPT','PRODUCTION_DONE') NOT NULL,
  aggregate_id BIGINT NOT NULL,
  idempotency_key VARCHAR(60) NOT NULL UNIQUE,    -- GOODS_RECEIPT-123
  payload JSON NOT NULL,
  status ENUM('PENDING','RETRY','SENDING','SENT','FAILED') NOT NULL,
  retry_count INT NOT NULL DEFAULT 0,
  next_retry_at DATETIME(3) NOT NULL,              -- 실제 시각
  locked_until DATETIME(3) NULL,                   -- 실제 시각, SENDING 점유 만료
  last_error VARCHAR(500) NULL,
  created_at DATETIME(3) NOT NULL, sent_at DATETIME(3) NULL,
  KEY idx_outbox_relay (status, next_retry_at)
);
CREATE TABLE interface_log (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  outbox_id BIGINT NOT NULL,
  http_status INT NULL, error VARCHAR(500) NULL,
  duration_ms INT NOT NULL, requested_at DATETIME(3) NOT NULL,
  KEY idx_log_outbox (outbox_id)
);
CREATE TABLE business_clock (
  id TINYINT PRIMARY KEY,                          -- 항상 1행
  sim_time DATETIME NOT NULL, speed INT NOT NULL, updated_at DATETIME(3) NOT NULL
);
```

### 3.1.1 이후 마이그레이션으로 추가한 스키마

`V1__schema.sql`은 그대로 두고, 구현에 필요해 추가한 것은 새 마이그레이션으로 넣는다.

```sql
-- V3 (M2): MRP 경계 판정용 직전 clock 호출 시각, 번호 일련번호
ALTER TABLE business_clock ADD COLUMN last_clock_at DATETIME NULL;   -- 직전 POST /api/sim/clock의 가상 시각
CREATE TABLE number_sequence (
  seq_key VARCHAR(40) PRIMARY KEY,                 -- 예: PP-261201, PO-261201
  last_no INT NOT NULL                             -- 행 잠금으로 하나씩 올린다
);

-- V4 (M2): MRP 실패 사유, Spring Batch 메타 테이블(BATCH_*, 프레임워크 기본 스키마 그대로)
ALTER TABLE mrp_run ADD COLUMN last_error VARCHAR(500) NULL;

-- V5 (M3): 입고 직후 재고. 멱등 재요청에 같은 본문을 돌려주고 GOODS_RECEIVED 이벤트에 싣는다
ALTER TABLE goods_receipt ADD COLUMN on_hand_after INT NOT NULL DEFAULT 0;

-- V6 (M8): 전체 생산 순번(VIN의 순번과 같은 값). 3D 월드가 주차칸과 차 색을 이 값으로 정한다
ALTER TABLE vehicle ADD COLUMN seq INT NOT NULL;   -- UNIQUE. 기존 행은 VIN의 순번으로 채운다
```

### 3.2 설계 원칙

- 창고는 1곳만 둔다. `warehouse` 테이블은 확장 단계에서 추가한다.
- `inventory.on_hand_qty`는 항상 해당 품목 `lot.remaining_qty`(AVAILABLE)의 합과 같아야 한다. 통합 테스트에서 매번 검증한다.
- QUARANTINED LOT의 잔량은 `on_hand_qty`에서 빼고, 생산에 쓰지 않는다.
- 모든 재고 변동은 `inventory_tx`에 한 줄씩 남긴다. 재고를 직접 수정하는 API는 만들지 않는다.
- 잠금 뒤에 "이미 처리됐는지"를 다시 확인하는 처리는 잠금 조회를 트랜잭션의 첫 문장으로 둔다. MySQL(REPEATABLE READ)의 일반 조회는 트랜잭션의 첫 조회 시점 모습만 보므로, 잠금보다 먼저 조회하면 잠금을 기다린 뒤에도 다른 요청이 방금 커밋한 내용이 보이지 않는다. 최신 값이 필요한 확인은 잠금 조회로 한다.
- `inventory` 행은 BUY 품목을 등록할 때 재고 0으로 함께 만든다. 입고·생산은 행이 있다고 보고 잠그기만 한다.
- FK는 마스터에만 건다. 대량 테이블(`lot_consumption`, `inventory_tx`, `interface_log`)은 인덱스만 두고 애플리케이션에서 정합성을 보장한다.
- 재고를 바꾸는 처리(입고, 생산, 불량 등록·종료)는 `inventory` 행을 `SELECT … FOR UPDATE`로 잠근다(비관적 락). 잠금 순서는 항상 inventory(`item_id` 오름차순) → lot이다. 입고처럼 납품·발주 행도 잠그는 처리는 그 앞에 delivery → purchase_order를 먼저 잠근다(전체 순서: delivery → purchase_order → inventory → lot). 생산은 inventory 다음에 생산계획 행을 잠근다(inventory → production_plan → lot). 낙관적 락 구현은 전략 인터페이스 뒤에 두고 8.2 비교 측정에만 쓴다.
- 번호의 일련번호는 `number_sequence`에서 행 잠금으로 뽑는다(업무 트랜잭션과 같은 트랜잭션. 롤백되면 번호도 되돌아가 빈 번호가 생기지 않는다).
- 번호 형식: 생산계획 `PP-yyMMdd-001`, MRP 실행 `MRP-yyMMdd-001`, PO `PO-yyMMdd-0001`, 납품 `DLV-{협력사}-{순번}`, 입고 `GR-yyMMdd-0001`, LOT `{short_code}-yyMMdd-001`(초기재고 LOT은 `{short_code}-INIT-001`), 품질 `QI-yyMMdd-001`, VIN `KDA1{S|P}{6자리 순번}`(글자는 사양 코드의 `-` 뒤 첫 글자: `DA1-STD` → S, `DA1-PRM` → P. 순번은 사양 구분 없이 전체 통합이고 `number_sequence`에서 뽑는다). 날짜는 가상 시각 기준.

### 3.3 기초 데이터 (Flyway `V2__seed.sql`)

차종은 **다운 DA1** 하나, 사양은 `DA1-STD`(옵션 FABRIC)과 `DA1-PRM`(옵션 LEATHER) 두 가지다.

| 품목코드 | 이름 | 유형 | 조달 | 리드타임(h) | 안전재고 | 발주단위 | 초기재고 | 협력사 |
| --- | --- | --- | --- | --: | --: | --: | --: | --- |
| V-DA1 | 다운 DA1 | FG | MAKE | 0 | 0 | 1 | 0 | - |
| A-SEAT | 시트 모듈 | ASSY | MAKE | 0 | 0 | 1 | 0 | - |
| A-DOOR | 도어 모듈 | ASSY | MAKE | 0 | 0 | 1 | 0 | - |
| P-FRM | 시트 프레임 | PART | BUY | 12 | 5 | 1 | 6 | SUP-01 대한시트 |
| P-FAB | 직물 시트커버 | PART | BUY | 10 | 4 | 1 | 40 | SUP-02 한빛트림 |
| P-LEA | 가죽 시트커버 | PART | BUY | 10 | 2 | 1 | 2 | SUP-02 한빛트림 |
| P-PNL | 도어 패널 | PART | BUY | 14 | 8 | 1 | 12 | SUP-03 성진프레스 |
| P-MTR | 윈도 모터 | PART | BUY | 16 | 8 | 1 | 10 | SUP-04 동아전장 |
| P-TIR | 타이어 | PART | BUY | 10 | 8 | 4 | 20 | SUP-05 세진타이어 |
| P-BLT | 볼트 M8 | PART | BUY | 6 | 50 | 100 | 150 | SUP-06 우진볼트 |

| 상위 | 하위 | 개당 수량 | 옵션 |
| --- | --- | --: | --- |
| V-DA1 | A-SEAT | 2 | 공통 |
| V-DA1 | A-DOOR | 4 | 공통 |
| V-DA1 | P-TIR | 4 | 공통 |
| V-DA1 | P-BLT | 20 | 공통 |
| A-SEAT | P-FRM | 1 | 공통 |
| A-SEAT | P-FAB | 1 | FABRIC |
| A-SEAT | P-LEA | 1 | LEATHER |
| A-SEAT | P-BLT | 8 | 공통 |
| A-DOOR | P-PNL | 1 | 공통 |
| A-DOOR | P-MTR | 1 | 공통 |
| A-DOOR | P-BLT | 6 | 공통 |

위 초기재고는 MRP 골든 테스트(9장)용이다.

- 시드의 나머지 값: BOM `valid_from`은 `2026-01-01`, FG·ASSY의 `short_code`는 `DA1`·`SEAT`·`DOOR`, `inventory` 행은 BUY 품목 7개만 만든다.
- 1행짜리 테이블의 초기값: `business_clock`은 `2026-12-01T06:00`·배속 0, `line_status`는 RUNNING. `POST /api/admin/reset`도 같은 값으로 복원한다.

- 초기재고가 있는 품목마다 LOT을 1개 만든다: `{short_code}-INIT-001`, 기본 협력사, `goods_receipt_id` NULL, `received_at = 2026-12-01T00:00`, 상태 AVAILABLE. `inventory_tx`는 ADJUST(`ref_type = 'INIT'`)로 한 줄 남긴다.
- Flyway 위치는 `db/migration`(`V1__schema.sql`, `V2__seed.sql`)과 `db/local`(`R__seed_local.sql`)로 나눈다. Flyway는 폴더가 달라도 버전 번호를 함께 쓰므로, 로컬 시드는 버전 없는 반복 마이그레이션으로 두고 여러 번 실행돼도 결과가 같게 쓴다. `local` 프로필만 `db/local`을 읽고, 테스트는 `db/local`을 쓰지 않는다.
- `R__seed_local.sql`은 시뮬레이터용으로 초기재고를 차 48대분으로 키운다. 새 LOT을 만들지 않고 INIT LOT의 수량을 키운다(`inventory`, `inventory_tx`도 같이 맞춘다).
  - 48대분 = 품목마다 `대당 소요량 × 48`: P-FRM 96, P-FAB 96, P-LEA 96, P-PNL 192, P-MTR 192, P-TIR 192, P-BLT 2,880. 직물과 가죽은 사양에 따라 하나만 쓰지만 둘 다 48대분을 둔다.
- `R__seed_local.sql`은 BUY 품목의 안전재고도 하루 생산분으로 올린다(시뮬레이션 전용. 위 표의 값은 테스트와 기본 시드에 그대로 쓴다): 대당 소요량 × 16대, 시트커버는 사양별 하루 최대 주문분. P-FRM 32, P-FAB 24, P-LEA 10, P-PNL 64, P-MTR 64, P-TIR 64, P-BLT 960. 라인은 열린 계획이 있으면 납기보다 먼저 만들기 시작하므로(FR-SIM-13), 안전재고가 차 2대분이면 아침마다 그날 납품이 올 때까지 라인이 선다(M9의 1차 비교에서 30일에 평균 54시간).
- `POST /api/admin/reset`(local 프로필만): 업무 데이터(계획, MRP, 발주, 납품, 입고, 재고 이력, 생산, 품질, 통보, 연계)를 지우고, 재고·LOT·라인·협력사 상태·업무 시계·채번을 시드 상태로 되돌린다. 마스터(품목, BOM, 협력사, 사양)는 건드리지 않는다. INIT LOT은 현재 시드의 수량(local이면 48대분)으로 돌아간다. 응답은 204.

## 4. 부품다있소 기능 요구사항

모든 업무 시각은 `BusinessClock.now()`(가상 시각)을 쓴다. 도메인 이벤트는 트랜잭션 커밋 후(`@TransactionalEventListener(phase = AFTER_COMMIT)`)에만 WebSocket으로 보낸다.

### 4.1 업무 시계

- **FR-CLK-01** 시뮬레이터가 가상 1시간마다 `POST /api/sim/clock`으로 현재 가상 시각과 배속을 보낸다. 부품다있소는 `business_clock`을 갱신하고 `CLOCK` 이벤트를 방송한다.
- **FR-CLK-02** 시각은 되돌리지 않는다. `POST /api/sim/clock`에 현재보다 이른 시각이 오면 400 `CLOCK_BACKWARD`.
- **FR-CLK-03** 가상 시각이 00·06·12·18시 경계를 넘으면 `POST /api/sim/clock` 처리 안에서 MRP를 **동기로** 실행한 뒤 응답한다(4.3). 경계 판정은 업무 시계가 아니라 **직전 `POST /api/sim/clock` 호출의 시각**과 이번 호출의 시각을 비교한다(`X-Sim-Time` 헤더가 시계를 먼저 전진시켜도 트리거를 놓치지 않는다). 응답은 항상 200이고 MRP를 실행했으면 `mrp: {runNo, status}`를 담는다(실행하지 않았으면 `null`). MRP가 실패해도 200이며 실패는 `mrp_run`에만 남긴다. 수동 실행과 겹쳐 `MRP_RUNNING`이면 시계 쪽 실행은 건너뛰고 로그를 남긴다. 판정 규칙은 "직전 시각 < 경계 ≤ 이번 시각"이고, 한 번에 경계를 여러 개 넘어도 한 번만 실행한다(기준 시각은 이번 호출의 시각). 첫 호출의 직전 시각은 시드 값(`2026-12-01T06:00`)이다. `partflow.mrp.enabled=false`면 시계 트리거를 하지 않는다.
- **FR-CLK-04** 시뮬레이터의 모든 호출에는 `X-Sim-Time` 헤더(가상 시각)가 붙는다. 부품다있소의 필터가 이 값으로 업무 시계를 전진시킨다. 현재보다 이른 값은 무시한다(에러 아님). 정각의 `POST /api/sim/clock`은 `CLOCK` 방송과 MRP 트리거용으로 유지한다. 헤더 형식이 틀리면 400 `VALIDATION_FAILED`.

### 4.2 품목·BOM

- **FR-BOM-01** 품목 등록·수정·비활성화. 코드 접두사는 FG `V-`, ASSY `A-`, PART `P-`. BOM에 쓰이는 품목은 비활성화할 수 없다(409 `ITEM_IN_USE`). `DELETE /api/items/{itemCode}`는 삭제가 아니라 비활성화다. 이미 있는 품목코드로 등록하면 409 `DUPLICATE_CODE`(비활성 품목의 코드도 다시 쓸 수 없다). 수정은 이름·리드타임·안전재고·발주단위·기본 협력사만 되고 코드와 유형은 바꿀 수 없다. BUY 품목을 등록하면 같은 트랜잭션에서 재고 0인 `inventory` 행을 함께 만든다(MAKE 품목은 만들지 않는다).
- **FR-BOM-02** BOM 등록 검증: 부모 ≠ 자식, `qty_per ≥ 1`, 부모와 자식 모두 활성 품목(비활성이면 409 `ITEM_INACTIVE`), 같은 부모·자식·옵션의 유효기간 겹침 금지(409 `BOM_OVERLAP`). 수정 `PUT /api/boms/{id}`는 `qty_per`, `valid_to`만 바꿀 수 있고 같은 검증을 한다. 부모·자식·옵션을 바꾸려면 삭제 후 다시 등록한다.
- **FR-BOM-03** 순환 참조 금지: 새 자식에서 정전개했을 때 부모가 나오면 400 `BOM_CYCLE`. 최대 깊이 10, 넘으면 400 `BOM_TOO_DEEP`. 순환과 깊이는 LLC와 마찬가지로 유효기간·옵션과 관계없이 모든 BOM 행으로 판정한다. 깊이는 최상위 품목을 레벨 0으로 셌을 때 가장 깊은 품목의 레벨이다. 부모와 자식이 같은 품목이면 `BOM_CYCLE`.
- **FR-BOM-04** 정전개 `GET /api/boms/{itemCode}/explode?spec=&date=`: MySQL `WITH RECURSIVE`(MyBatis)로 조회. 응답은 트리 구조이고 노드마다 `level`, `qtyPer`, `totalQty`(루트 1개 기준 누적)를 담는다.
- **FR-BOM-05** 역전개 `GET /api/boms/{itemCode}/where-used`: 이 품목을 쓰는 상위 품목을 최상위까지. 응답은 트리가 아니라 평면 목록이고, 같은 품목이 여러 경로로 쓰이면 경로마다 한 행을 준다. 행마다 `level`(직접 상위가 1), `qtyPer`, `totalQty`(그 상위 품목 1개에 들어가는 수량), `optionCode`, `path`(예: `P-BLT < A-SEAT < V-DA1`)를 담는다. `qtyPer`와 `optionCode`는 경로의 마지막 연결(그 상위 품목 바로 아래) 값이다. 기준일은 업무 시각의 오늘이다.
- **FR-BOM-06** 적용 규칙: `valid_from ≤ 기준일 < valid_to`인 행만, 옵션은 `option_code IS NULL` 또는 사양의 `spec_option`에 있는 것만. `spec`을 안 주면 모든 옵션을 포함해 보여주고 옵션 코드를 표시한다.
- **FR-BOM-07** BOM이 바뀌면(등록·수정·삭제) 전체 LLC를 같은 트랜잭션에서 다시 계산한다. 시드 기준 결과: V-DA1 0, A-SEAT·A-DOOR·P-TIR 1, 나머지 2(P-BLT는 레벨 1과 2에 모두 나오므로 2). LLC는 유효기간·옵션과 관계없이 모든 BOM 행으로 계산한다(기준일에 따라 값이 바뀌지 않게).

### 4.3 MRP

- **FR-MRP-01** 실행: 수동 `POST /api/mrp/runs` `{runNo?}` 또는 FR-CLK-03. `runNo`가 없으면 새 실행이고, 있으면 그 FAILED 실행을 재시작한다(FR-MRP-05. FAILED가 아니면 409 `INVALID_STATE`). 수동 실행의 기준 시각은 업무 시계의 현재 시각이다. 실행은 동기이고, 끝난 뒤 201로 실행 요약(`runNo`, `status`, `plannedOrderCount`, `lastError` 등)을 준다. 계산이 실패해도 201이며 `status`가 FAILED다. 동시에 하나만 실행(이미 RUNNING이면 수동 실행은 409 `MRP_RUNNING`, 시계 트리거는 건너뜀).
- **FR-MRP-02** 대상: 상태 OPEN·IN\_PROGRESS이고 `due_at ≤ 기준시각 + horizon`(기본 72시간)인 생산계획. 계획별 남은 수량 = `qty − produced_qty`.
- **FR-MRP-03** 계산 순서:
  1. 계획마다 사양의 옵션을 적용해 정전개하고, BUY 품목별 총소요 = 남은 수량 × `totalQty`를 합산한다. 품목별 `need_by` = 그 품목을 쓰는 계획 중 가장 이른 `due_at` − 24시간.
  2. MAKE 품목(ASSY)은 라인에서 바로 조립하므로 재고 0, 발주 없음(MVP).
  3. BUY 품목을 LLC 오름차순으로 처리한다. `입고예정` = 상태 SENT·ACKED·SHIPPED·PARTIAL인 발주의 `qty − received_qty` 합. `현재고` = `inventory.on_hand_qty`.
  4. `순소요 = max(0, 총소요 + 안전재고 − 현재고 − 입고예정)`, `발주량 = ceil(순소요 / lot_size) × lot_size`.
  5. `order_by = need_by − lead_time_hours`. 현재 시각보다 이르면 현재 시각으로 바꾸고 `late = true`.
  6. horizon 안의 소요를 품목당 한 버킷으로 합치는 것은 의도한 단순화다. README에 한계로 적고, 시간대별 버킷은 확장 과제로 둔다.
  7. `mrp_result`에는 총소요가 0보다 큰 BUY 품목만 저장한다(발주량이 0인 행도 포함).
  8. BOM 전개의 기준일은 기준 시각의 날짜다. 발주량이 0이면 `order_by`는 비운다.
- **FR-MRP-04** 계산 로직은 DB에 의존하지 않는 순수 클래스 `MrpCalculator`로 만들고 단위 테스트한다. 배치는 입출력만 담당한다.
- **FR-MRP-05** Spring Batch `mrpJob`: Step 1 계획 읽기·전개·총소요 집계, Step 2 품목별 네팅(chunk 500) → `mrp_result` 저장, Step 3 자동 발주. JobParameter `runNo`, `baseAt`. 실패하면 `mrp_run.status = FAILED`, 같은 `runNo`로 재시작 가능(`POST /api/mrp/runs`에 `runNo`를 넣어 호출). 재시작은 FAILED 행을 재사용한다: RUNNING으로 바꾸고 그 실행의 기존 `mrp_result`를 지운 뒤 처음부터 다시 계산한다. `mrp_run` 행은 같은 `runNo`를 재사용하되, Spring Batch에는 재시도마다 새 실행으로 등록한다(실패한 단계부터 이어 돌지 않게). 실패 사유는 `mrp_run.last_error`에 남긴다. 실행 중 앱이 죽어 RUNNING으로 남은 행은 앱 시작 때 FAILED로 바꾼다. 이 정리는 부품다있소 API가 **단일 인스턴스**로 뜬다는 전제다(여러 인스턴스면 다른 인스턴스가 돌리는 실행을 FAILED로 만들 수 있다).
- **FR-MRP-06** 자동 발주(`partflow.mrp.auto-release=true`): 발주량 > 0인 품목마다 기본 협력사로 PO를 CREATED로 만들고 곧바로 SENT로 바꾼다. PO의 `late`에는 계산 결과의 `late`를 저장한다. SENT가 되면 Outbox `PURCHASE_ORDER`를 적재하고 `PO_SENT` 이벤트를 보낸다. 발주를 만들기 전에 발주량 > 0인 전 품목의 기본 협력사와 단가를 먼저 검사한다. 하나라도 없으면 발주를 하나도 만들지 않고 실행을 FAILED로 하며, `last_error`에 문제 품목 코드를 남긴다. M2에서는 SENT 때 앱 내부 이벤트만 발행하고, Outbox 적재는 M5, `PO_SENT` 방송은 M6에서 붙인다. `auto-release=false`면 CREATED로 두고 `POST /api/purchase-orders/{poNo}/send`(FR-PO-04)로 보낸다.
- **FR-MRP-07** 결과 조회: `GET /api/mrp/runs`, `GET /api/mrp/runs/{runNo}/results`.

### 4.4 발주·납품·입고

발주 상태는 아래 표의 전이만 허용한다. 허용되지 않은 전이는 409 `INVALID_STATE`.

| 현재 | 다음 | 계기 |
| --- | --- | --- |
| CREATED | SENT, CANCELED | 발주 전송, 취소 |
| SENT | ACKED, CANCELED | 협력사 확인, 취소 |
| ACKED | SHIPPED | 납품 등록 |
| SHIPPED | PARTIAL, RECEIVED | 입고(잔량 있음 / 없음) |
| PARTIAL | SHIPPED, RECEIVED | 보충 납품 등록, 입고로 잔량 0 |

- **FR-PO-01** 협력사 발주 조회 `GET /api/suppliers/{code}/purchase-orders?status=`(예: `SENT`, `PARTIAL`). 응답에 `urgent`, `late`, 출하 가능 잔량을 담는다. `status`는 여러 개를 줄 수 있고(`?status=SENT&status=PARTIAL`), 없으면 전체다. 관리자용 `GET /api/purchase-orders?status=&itemCode=`도 같은 응답이다.
- **FR-PO-02** 협력사 확인 `POST /api/purchase-orders/{poNo}/ack` → ACKED.
- **FR-PO-03** 수동 발주 `POST /api/purchase-orders` `{itemCode, qty, needBy, urgent}`: 기본 협력사와 그 단가로 PO를 CREATED로 만든다. `order_by`와 `late`는 MRP와 같은 규칙이다(`need_by − 리드타임`, 이미 지났으면 현재 업무 시각으로 바꾸고 `late`). BUY 품목이 아니거나 기본 협력사·단가가 없으면 409 `ITEM_NOT_ORDERABLE`, 비활성 품목이면 409 `ITEM_INACTIVE`.
- **FR-PO-04** 발주 전송 `POST /api/purchase-orders/{poNo}/send`: CREATED → SENT. Outbox `PURCHASE_ORDER` 적재와 `PO_SENT` 이벤트는 FR-MRP-06과 같다.
- **FR-PO-05** 발주 취소 `POST /api/purchase-orders/{poNo}/cancel`: CREATED·SENT에서만. SENT에서 취소하면 Outbox `PURCHASE_ORDER_CANCEL`을 적재해 ERP에 알린다.
- **FR-DLV-01** 납품 등록 `POST /api/deliveries` `{deliveryNo, poNo, qty, shippedAt, eta}`: `qty ≤ 출하 가능 잔량`(= `qty − received_qty − 운송 중(IN_TRANSIT) 수량`), 넘으면 400 `QTY_MISMATCH`. 납품 등록은 발주가 ACKED·PARTIAL일 때만 가능하다. 한 발주에 운송 중인 납품은 1건뿐이며, SHIPPED 상태에서 또 등록하면 409 `INVALID_STATE`. delivery IN\_TRANSIT, 발주 SHIPPED, `TRUCK_DEPARTED` 이벤트. 이벤트의 `late`는 서버가 `eta > need_by`로 계산한다. 같은 `deliveryNo`가 다시 오면 핵심 값(`poNo`, `qty`)을 기존 건과 비교한다. 같으면 기존 건을 200으로 돌려주고(멱등), 다르면 409 `IDEMPOTENCY_CONFLICT`. 어느 쪽이든 아무것도 바꾸지 않는다. `eta`가 `shippedAt`보다 이르면 400.
- **FR-DLV-02** 납품 지연 `POST /api/deliveries/{deliveryNo}/delay` `{newEta}`: IN\_TRANSIT인 납품의 `eta`를 바꾸고 `DELIVERY_DELAYED` 이벤트(`late`는 새 eta로 다시 계산)를 보낸다. `newEta`는 기존 `eta`보다 늦어야 한다(아니면 400). IN\_TRANSIT이 아니면 409 `INVALID_STATE`.
- **FR-GR-01** 입고 `POST /api/goods-receipts` `{deliveryNo, passQty, failQty}`. `passQty + failQty = 납품 수량`이 아니면 400. 다음을 **한 트랜잭션**으로 처리한다.
  1. `goods_receipt` 저장
  2. `passQty > 0`이면 LOT 생성(AVAILABLE). 합격 0건이면 LOT과 `inventory_tx`를 만들지 않고 응답의 `lotNo`는 null이다
  3. `inventory` 행을 `SELECT … FOR UPDATE`로 잠그고 `on_hand_qty += passQty`(3.2의 잠금 규칙. 동시 요청은 모두 성공해야 한다. `inventory` 행은 품목 등록 때 만들어져 있다). 입고 직후 재고를 `goods_receipt.on_hand_after`에 저장한다
  4. `inventory_tx` GR 기록
  5. delivery ARRIVED, 발주 `received_qty`에 **합격 수량만** 더한다. 잔량(`qty − received_qty`)이 0이면 RECEIVED, 남으면 PARTIAL. 불합격분은 협력사가 보충 납품한다(FR-SIM-11)
  6. `passQty > 0`이면 Outbox `GOODS_RECEIPT` 적재(합격 0건이면 전표를 보내지 않는다)
- **FR-GR-02** 같은 `deliveryNo`로 다시 입고하면 핵심 값(`passQty`, `failQty`)을 기존 입고와 비교한다. 같으면 200과 처음과 같은 본문을 돌려주고, 다르면 409 `IDEMPOTENCY_CONFLICT`. 어느 쪽이든 아무것도 바꾸지 않는다. 동시에 같은 요청이 와도 한 번만 처리되도록 납품 행을 먼저 잠근 뒤 기존 입고를 확인한다(`goods_receipt.delivery_id` UNIQUE는 마지막 안전장치).
- **FR-GR-03** 커밋 후 `GOODS_RECEIVED` 이벤트(당시 재고 포함).

### 4.5 생산

- **FR-PRD-01** 차 생산 `POST /api/vehicles` `{specCode?}`: `specCode`는 선택 항목이다. 있으면 해당 사양의 열린 계획(OPEN·IN\_PROGRESS) 중 `due_at`이 가장 이른 것이 후보다. 없으면 열린 계획 전체를 `due_at` 순으로 훑어, 부품이 모두 있어 만들 수 있는 첫 계획으로 생산한다. 열린 계획이 없으면 409 `NO_OPEN_PLAN`. BOM 전개의 기준일은 업무 시각의 오늘이다.
- **FR-PRD-02** 정전개로 BUY 품목별 필요 수량을 구한다. 필요한 품목의 `inventory` 행을 `item_id` 오름차순으로 `SELECT … FOR UPDATE`로 잠근 뒤, 품목별 AVAILABLE LOT을 `received_at, id` 순으로 잠그고 선입선출로 차감한다(3.2의 잠금 규칙, 교착 방지). 잠금은 다음 순서로 한다: ① 열린 계획들의 사양에 필요한 BUY 품목의 `inventory` 행(`item_id` 오름차순) ② 열린 계획 행(납기 순. 잠금을 기다리는 동안 다른 요청이 계획을 끝냈을 수 있어 최신 값을 다시 읽는다) ③ 고른 계획에 필요한 LOT. 한 차에 같은 품목의 LOT이 여러 개 걸치면 `lot_consumption`에 LOT마다 한 행을 남긴다.
- **FR-PRD-03** 후보 계획을 전부 만들 수 없을 때만 전체 롤백하고 409 `INSUFFICIENT_STOCK` + `missing: [{itemCode, required, available}]`(가장 이른 계획 기준). `specCode` 없이 호출했고 열린 계획을 전부 만들 수 없을 때만, 라인이 RUNNING이었으면 별도 트랜잭션으로 STOPPED로 바꾸고 `LINE_STOPPED`를 한 번만 보낸다. `specCode`를 지정한 생산이 재고 부족으로 실패하면 409만 주고 라인 상태는 바꾸지 않는다(그 사양만 못 만드는 것이므로). "한 번만"은 별도 트랜잭션에서 RUNNING일 때만 STOPPED로 바꾸고, 실제로 바뀐 경우에만 이벤트를 내는 것으로 보장한다.
- **FR-PRD-04** 성공 시 한 트랜잭션으로: `vehicle` 생성, LOT별 `lot_consumption`, LOT 잔량 차감(0이면 DEPLETED), `inventory` 차감, `inventory_tx` ISSUE, 계획 `produced_qty + 1`(다 채우면 DONE, 아니면 IN\_PROGRESS), Outbox `PRODUCTION_DONE`. 라인이 STOPPED였으면 RUNNING으로 바꾸고 `LINE_RESUMED`. 커밋 후 `CAR_PRODUCED`. 라인 재개는 `specCode` 유무와 관계없이, 생산에 성공했을 때 정지 상태였다면 한다. M4에서는 앱 내부 이벤트만 발행하고 Outbox `PRODUCTION_DONE`은 M5, WebSocket은 M6에서 붙인다. 라인 상태는 `GET /api/line-status`로 본다.

### 4.6 추적·품질

- **FR-QA-01** 불량 등록 `POST /api/quality-issues` `{lotNo, source, description}`: LOT을 QUARANTINED로 바꾸고 남은 수량을 `on_hand_qty`에서 뺀다(`inventory_tx` ADJUST). 응답과 `QUALITY_ISSUE` 이벤트에 영향 차량 수와 VIN 목록(최대 200개)을 담는다. DEPLETED LOT에도 등록할 수 있고, 이때는 재고 변동 없이 LOT 상태를 그대로 둔다. 열린 이슈가 이미 있는 LOT이면 409 `ISSUE_ALREADY_OPEN`. 격리는 AVAILABLE LOT에만 적용된다.
- **FR-QA-03** 이슈 종료 `POST /api/quality-issues/{issueNo}/close` `{disposition: SCRAP | RELEASE}` → CLOSED. SCRAP은 LOT 잔량을 0으로 하고 DEPLETED로 바꾼다. RELEASE는 LOT을 AVAILABLE로 되돌리고 재고를 복원한다(`inventory_tx` ADJUST). 커밋 후 `QUALITY_ISSUE_CLOSED` 이벤트를 보낸다. 폐기·복원은 격리 중(QUARANTINED)인 LOT에만 적용한다. DEPLETED LOT에 걸린 이슈는 LOT과 재고를 건드리지 않고 이슈만 닫는다. SCRAP은 격리 때 이미 재고에서 뺐으므로 재고가 바뀌지 않고 `inventory_tx`도 남기지 않는다(LOT 잔량만 0이 된다). OPEN이 아닌 이슈를 닫으려 하면 409 `INVALID_STATE`.
- **FR-QA-04** 의심 LOT 조회 `GET /api/quality/suspects`: 최근 168시간(가상) 클레임이 3건 이상이고 품질 이슈 이력이 없는(OPEN·CLOSED 모두 없는) LOT 목록.
- **FR-TRC-01** 정방향 `GET /api/trace/lots/{lotNo}/vehicles?page=&size=`: 이 LOT이 들어간 차량과 투입 수량.
- **FR-TRC-02** 역방향 `GET /api/trace/vehicles/{vin}/lots`: 품목·LOT·협력사·입고일·수량.
- **FR-TRC-03** 리콜 대상 `GET /api/recalls`: OPEN이거나 SCRAP으로 종료된 품질 이슈의 LOT이 들어간 차량 전체(중복 제거). RELEASE로 종료된 이슈는 제외한다. 이벤트·스냅샷의 `recall` 값도 같은 기준이다. 응답은 차량당 한 행이고, 원인이 된 LOT 번호와 이슈 번호 목록을 함께 담는다.
- **FR-QA-02** 정비 클레임 `POST /api/service-claims` `{vin, itemCode, symptom, lotNo?}`: `lotNo`가 있으면 그 차에 투입된 LOT인지 검증하고 쓴다. 없으면 `lot_consumption`에서 그 차·품목의 투입 수량이 가장 많은 LOT(같으면 먼저 입고된 LOT)을 골라 저장한다. 같은 LOT의 클레임이 최근 168시간(가상) 안에 3건 이상이면 `QUALITY_SUSPECT` 이벤트를 보낸다. 자동 불량 등록은 하지 않는다(담당자 판단). `lotNo`가 그 차에 투입된 LOT이 아니면 400 `VALIDATION_FAILED`. 그 차에 투입되지 않은 품목의 클레임은 거절하지 않고 LOT 없이(`lot_id` NULL) 저장한다. `QUALITY_SUSPECT`는 3건 이상이 되는 클레임마다 낸다(3건째, 4건째…). 이미 품질 이슈 이력이 있는 LOT은 내지 않는다.
- **FR-SUP-01** 협력사 통보 `POST /api/suppliers/{code}/notices` `{type: HALT|DELAY|RESUME, fromAt, toAt, message}`: `supplier.status`를 바꾸고 `SUPPLIER_NOTICE` 이벤트. MRP는 상태를 보지 않고 평소처럼 발주한다(지연은 현실처럼 생산 중단으로 드러난다). HALT는 HALTED로, RESUME은 ACTIVE로 바꾸고, DELAY는 상태를 바꾸지 않고 기록만 한다. 통보는 `purchase` 패키지에 둔다(협력사와 주고받는 일).

### 4.7 본사 ERP 연계

| Outbox 유형 | 적재 시점 | ERP 전표 | 멱등키 |
| --- | --- | --- | --- |
| PURCHASE\_ORDER | 발주 SENT | 구매오더 | `PURCHASE_ORDER-{poId}` |
| PURCHASE\_ORDER\_CANCEL | SENT 발주 취소 | 구매오더 취소 | `PURCHASE_ORDER_CANCEL-{poId}` |
| GOODS\_RECEIPT | 입고 처리(합격 수량 > 0일 때만) | 매입전표(합격 수량 × 단가) | `GOODS_RECEIPT-{grId}` |
| PRODUCTION\_DONE | 차 생산 | 자재출고 전표 | `PRODUCTION_DONE-{vehicleId}` |

- **FR-ERP-01** Relay: `@Scheduled(fixedDelay = 1000)`(실제 시간). 잠금과 전송을 분리해 세 단계로 처리한다. 주기·배치 크기·병렬 수·잠금 시간은 설정(`partflow.erp.relay.*`)으로 바꿀 수 있고 기본값은 여기 적힌 값(1초, 20건, 10건, 30초)이다.
  1. 짧은 트랜잭션: `status IN (PENDING, RETRY) AND next_retry_at ≤ now`이거나 `status = SENDING AND locked_until < now`인 행을 20건씩 `FOR UPDATE SKIP LOCKED`로 집어 SENDING, `locked_until = now + 30초`로 바꾼다.
  2. 트랜잭션 밖에서 HTTP 전송(FR-ERP-02). 10건씩 병렬로 보낸다.
  3. 짧은 트랜잭션: 결과 기록(FR-ERP-02·03). 그 행이 아직 SENDING일 때만 기록한다(잠금 만료로 다시 집힌 행을 덮어쓰지 않게).

  `locked_until`이 지난 SENDING 건은 다시 대상이 되고, 그로 인한 중복 전송은 멱등키로 막는다.
- **FR-ERP-02** 전송: `POST {erp}/erp/api/documents`, 헤더 `Idempotency-Key`, 타임아웃 2초. 2xx면 SENT + `ERP_SENT` 이벤트. 본문은 `{type, payload}`다. `payload`는 유형별로 구매오더(발주 번호, 협력사·품목 코드, 수량, 단가, 금액, 필요 시각), 구매오더 취소(발주 번호), 매입전표(입고 번호, 발주 번호, 협력사·품목 코드, LOT 번호, 합격 수량, 단가, 금액 = 합격 수량 × 단가), 자재출고 전표(VIN, 사양, 계획 번호, 투입 LOT 목록)를 담는다. 타임아웃은 설정(`partflow.erp.timeout-ms`, 기본 2000)이다. 409 `DUPLICATE`도 SENT로 처리한다(이미 받은 전표다).
- **FR-ERP-03** 실패(5xx, 타임아웃, 연결 실패): `retry_count + 1`, `next_retry_at = now + min(2^retry_count, 60)초`, 상태 RETRY. `retry_count ≥ 5`면 FAILED + `ERP_FAILED` 이벤트. 4xx(409 제외)는 곧바로 FAILED. 실패하면 `retry_count`를 먼저 올리고 그 값으로 간격을 계산한다: 1~4번째 실패 뒤 2·4·8·16초를 기다리고, 5번째 실패에서 FAILED가 된다(전송 시도는 최대 5번). 횟수와 간격의 기준값은 설정(`partflow.erp.retry.*`)이고 기본값은 5회·1초·최대 60초다.
- **FR-ERP-04** 시도마다 `interface_log`에 기록한다. 타임아웃·연결 실패는 `http_status`를 비우고 `error`에 사유를 남긴다.
- **FR-ERP-05** 수동 재처리 `POST /api/interfaces/outbox/{id}/retry`(FAILED → RETRY, `retry_count = 0`), 현황 `GET /api/interfaces/outbox?status=`, 요약 `GET /api/interfaces/summary`. FAILED가 아닌 행을 재처리하려 하면 409 `INVALID_STATE`, 없는 id면 404. 요약은 상태별 건수와 유형×상태별 건수를 준다.

## 5. 시뮬레이터 요구사항

시뮬레이터는 다운자동차 주변 세계(딜러, 협력사, 물류, 생산 라인 작업자, 정비소)를 흉내 내는 별도 Spring Boot 앱이다. **부품다있소 DB에 직접 접근하지 않고 오직 부품다있소 REST API만 호출한다.** 상태는 메모리에 둔다.

### 5.1 가상 시계

- **FR-SIM-01** 시작 시각 `2026-12-01T06:00`(화요일). 가상 1시간 단위 스텝으로 진행한다. 한 스텝에서는 그 정각까지 예약된 작업(정각 작업 포함)을 먼저 실행하고, 그다음 `POST /api/sim/clock`을 보낸다(00시의 딜러 주문이 00시 MRP보다 앞선다). 한 스텝의 모든 호출이 응답을 받은 뒤에 다음 스텝으로 간다. 배속은 0(정지)·1·5·20이고 상한이다: 스텝 사이 실제 간격은 `1초 ÷ 배속`이며, 처리가 못 따라가면 건너뛰지 않고 실제 속도가 느려진다. MAX(`--sim.speed=MAX`)는 대기 없이 스텝을 반복한다.
- **FR-SIM-02** 가상 정각마다 부품다있소 `POST /api/sim/clock`. 응답의 MRP 상태가 FAILED면 로그만 남기고 계속 진행한다. 배속이 바뀌면 즉시 한 번 더 보낸다. 부품다있소로 가는 모든 호출에 `X-Sim-Time` 헤더(그 작업의 가상 시각)를 붙인다(FR-CLK-04).
- **FR-SIM-03** 내부 일정은 가상 시각 기준 우선순위 큐(`PriorityQueue<ScheduledTask>`)로 관리한다. 스텝마다 그 시간대의 작업을 가상 시각 순서대로 실행한다.
- **FR-SIM-04** 같은 마스터 시드(`sim.random-seed`)면 같은 흐름이 나와야 한다. 난수는 에이전트마다 따로 두고, 마스터 시드와 에이전트 이름에서 파생한다. 한 에이전트의 호출 횟수가 달라져도 다른 에이전트의 난수열은 바뀌지 않는다.
- **FR-SIM-05** 시작: 상태가 메모리에만 있으므로, 켜질 때 `sim.reset-on-start`(기본 true)면 초기화(5.5의 `/sim/reset`과 같은 동작)를 해 부품다있소와 시각을 맞춘다. 시작 배속은 `sim.speed`(기본 0, 정지)이고 `PUT /sim/speed`로 움직인다. 초기화에 실패하면(부품다있소가 아직 안 떴을 때 등) 정지 상태로 남고, `/sim/reset`을 다시 부르면 된다.
- **FR-SIM-06** `sim.stop-at`(가상 시각, 선택)을 주면 그 시각의 스텝까지 실행한 뒤 배속을 0으로 바꾼다. 테스트와 M9의 헤드리스 실행이 "가상 N일"을 정확히 끊는 데 쓴다. `sim.loop-enabled=false`면 스텝을 자동으로 돌리지 않는다(테스트가 스텝을 직접 실행할 때).
- **가상 시각의 단위**: 스텝은 1시간이지만 작업의 가상 시각은 분 단위다(라인의 15분 뒤 재시도 등). `10:15`의 작업은 `11:00` 스텝에서 실행되고, `X-Sim-Time`은 `10:15`다.

### 5.2 협력사 성격

| 코드 | 이름 | 납품 품목 | 준비(h) | 지연 확률 | 지연(h) | 검사 불합격률 | 운송(h) | 3D 위치(x, z) |
| --- | --- | --- | --: | --: | --- | --: | --: | --- |
| SUP-01 | 대한시트 | P-FRM | 6 | 10% | 6–12 | 1% | 4 | (-28, -18) |
| SUP-02 | 한빛트림 | P-FAB, P-LEA | 5 | 10% | 6–12 | 1% | 3 | (-17, -27) |
| SUP-03 | 성진프레스 | P-PNL | 8 | 15% | 6–12 | 2% | 5 | (-6, -32) |
| SUP-04 | 동아전장 | P-MTR | 9 | 40% | 8–16 | 3% | 5 | (6, -32) |
| SUP-05 | 세진타이어 | P-TIR | 4 | 10% | 6–12 | 0.5% | 4 | (17, -27) |
| SUP-06 | 우진볼트 | P-BLT | 2 | 5% | 4–8 | 0.5% | 2 | (28, -18) |

값은 `application.yml`의 `sim.suppliers`로 바꿀 수 있게 한다.

### 5.3 에이전트

- **FR-SIM-10 딜러**: 매일 00:00에 다음 날 주문을 만든다. STD 9–12대, PRM 3–5대(균등 분포). 사양마다 `POST /api/production-plans` `{specCode, qty, dueAt = 다다음 날 22:00}`. 시뮬레이터가 시작할 때(초기화 직후)에도 첫 주문을 한 번 넣는다: 수량 규칙은 같고 `dueAt`은 다음 날 22:00이다(첫날부터 라인이 돌 계획이 있어야 한다).
- **FR-SIM-11 협력사**: 매 정각 SENT 발주를 조회해 ACK. 출하 시각 = ACK + 준비 시간(+ 지연 확률에 걸리면 지연 시간). 공급 중단 중이면 중단이 끝날 때까지 미룬다. 출하 때 `POST /api/deliveries`(eta = 출하 + 운송 시간). PARTIAL 발주도 조회해, 출하 가능 잔량(FR-DLV-01)이 있으면 준비 시간의 절반 뒤에 그 잔량을 보충 납품한다.
- **FR-SIM-12 물류·검사**: eta에 수량마다 불합격률로 `failQty`를 정해 `POST /api/goods-receipts`.
- **FR-SIM-13 생산 라인**: 06:00–22:00 가동, 택트 60분(하루 최대 16대). 택트마다 `specCode` 없이 `POST /api/vehicles`를 부른다(어느 계획으로 만들지는 서버가 고른다, FR-PRD-01). 409 `INSUFFICIENT_STOCK`이면 15분 뒤 다시 시도하고, 409 `NO_OPEN_PLAN`이면 다음 택트까지 쉬다.
  - 라인은 시도 하나가 끝나면 다음 시도를 잡는다: 성공이나 `NO_OPEN_PLAN`이면 60분 뒤, `INSUFFICIENT_STOCK`이면 15분 뒤. 다음 시각이 22:00 이후면 다음 날 06:00이다.
- **FR-SIM-14 정비소**: 생산된 차마다 72–720시간 뒤 한 번 고장 여부를 굴린다. 기본 확률 0.2%, 숨은 불량 LOT이 들어간 차는 15%. 고장이면 `POST /api/service-claims`. 시뮬레이터는 생산 응답의 LOT 목록으로 어느 차에 숨은 불량이 들어갔는지 안다. 숨은 불량으로 인한 고장이면 클레임에 그 `lotNo`를 함께 보낸다. 고장 확률과 발생 시점은 `sim.claim.*` 설정으로 바꿀 수 있다.
- **FR-SIM-15 품질 담당자**: 가상 정각마다 `GET /api/quality/suspects`를 조회한다. 의심 LOT을 발견하면 24시간(가상) 뒤 `POST /api/quality-issues`(source `SERVICE_CLAIM`)로 등록한다. BASELINE·PARTFLOW 두 모드에서 똑같이 동작한다.

### 5.4 랜덤 사건

| 사건 | 하루 확률 | 동작 | 부품다있소 호출 |
| --- | --: | --- | --- |
| SUPPLIER\_HALT | 5% | 임의 협력사 24시간 출하 중단 | `notices` HALT, 끝나면 RESUME |
| LOGISTICS\_DELAY | 5% | 운송 중인 납품 전부 eta +6시간 | 납품마다 `POST /api/deliveries/{deliveryNo}/delay`(notices는 쓰지 않음) |
| HIDDEN\_DEFECT | 3% | 임의 협력사의 다음 납품 LOT을 몰래 불량으로 표시 | 없음(나중에 클레임으로 드러남) |
| SUPPLIER\_RECALL\_NOTICE | 수동만 | 협력사가 특정 LOT 불량을 직접 알림 | `quality-issues` source SUPPLIER\_NOTICE |

- **FR-SIM-20** 사건은 매일 12:00에 굴린다. 수동 발생 `POST /sim/events` `{type, supplierCode?, lotNo?}`.

### 5.5 제어 API (포트 8081)

| Method | Path | 설명 |
| --- | --- | --- |
| GET | `/sim/state` | 가상 시각, 배속, 라인 상태, 대기 작업 수, 협력사별 상태, `errorCount`, 누적 수치(생산 대수, 라인 정지·재개 횟수 등), 멈춘 이유 |
| PUT | `/sim/speed` | `{speed: 0\|1\|5\|20}` |
| POST | `/sim/events` | 사건 수동 발생 |
| POST | `/sim/reset` | 메모리 초기화 + 부품다있소 `POST /api/admin/reset`(local 프로필만) 호출 + 딜러의 첫 주문(FR-SIM-10). 배속은 `sim.speed`로 돌아간다 |
| GET | `/sim/report?mode=`, `/sim/report/compare?at=` | 누적 KPI, 두 모드 비교(FR-KPI-10, M9) |

3D 월드의 배속·사건 버튼은 이 API를 부른다(CORS는 `http://localhost:5173` 허용).

`/sim/state`의 라인 상태는 시뮬레이터가 기억하는 값이 아니라 부품다있소 `GET /api/line-status`의 응답을 그대로 전달한다(라인 상태의 기준은 부품다있소다). 제어 API와 스텝은 동시에 실행되지 않는다(수동 사건은 진행 중인 스텝이 끝난 뒤, 그때의 가상 시각으로 실행된다).

수동 사건의 `supplierCode`를 생략하면 임의 협력사다(SUPPLIER\_RECALL\_NOTICE는 `lotNo`가 없으면 그 협력사의 마지막 납품 LOT). 모르는 사건·협력사, 부품다있소가 거절한 불량 통보는 부른 쪽에 400으로 알리고 `errorCount`에는 세지 않는다(사람이 넣은 값의 문제다). 초기화 전에는 409, 부품다있소가 응답하지 않으면 503이다.

### 5.6 오류 처리

- 부품다있소 호출이 5xx나 연결 실패면 같은 요청을 1초 간격 3회 재시도한다. 납품·입고는 멱등키(`deliveryNo`)가 있어 재시도해도 안전하다.
- 재시도도 실패하면 시계를 멈추고(배속 0) 로그를 남긴다.
- 멈출 때 실패한 작업은 큐에 그대로 둔다. 배속을 다시 올리면 그 작업부터 실행한다(건너뛰면 납품이나 입고가 통째로 빠져 이후 흐름이 틀어진다).
- 재시도 횟수와 간격은 `sim.retry.*`로 바꿀 수 있다(기본 3회, 1초).
- **에러의 범위**: 예상한 409(`INSUFFICIENT_STOCK`, `NO_OPEN_PLAN`, 이미 열린 이슈가 있는 LOT의 `ISSUE_ALREADY_OPEN`)는 에러가 아니다. 그 밖의 4xx는 에러로 세어 `/sim/state`의 `errorCount`에 더하고 로그를 남긴 뒤 계속 진행한다(시계는 멈추지 않는다). 재시도 후에도 남은 5xx·연결 실패는 에러로 세고 시계를 멈춘다.
- **알려진 한계**: 생산계획 등록(`POST /api/production-plans`)과 차 생산(`POST /api/vehicles`)에는 멱등키가 없다. 서버가 처리했는데 응답만 받지 못한 경우 재시도하면 계획이나 차가 한 번 더 만들어질 수 있다. 납품·입고는 `deliveryNo`가 멱등키라 안전하다.

## 6. 3D 월드와 이벤트 스펙

3D 월드는 부품다있소가 보내는 이벤트와 스냅샷 API만 보고 그린다. 재고·상태를 스스로 계산하지 않고, 서버가 준 숫자를 그대로 보여준다. 스스로 계산하는 것은 트럭·차의 위치 보간뿐이다.

### 6.1 기술·연결

- Vite + TypeScript + Three.js(`three/examples/jsm/controls/OrbitControls`), 실시간은 `@stomp/stompjs`.
- 시작 시 `GET /api/world/snapshot`으로 초기 상태를 받고, `ws://localhost:8080/ws`에 연결해 `/topic/world`를 구독한다.
- 연결이 끊기면 5초마다 재연결하고, 다시 연결되면 스냅샷을 다시 받는다. 화면 상단에 연결 상태를 표시한다.
- 부품다있소는 `partflow.world.allowed-origins`(기본 `http://localhost:5173`)에 적힌 출처에만 `/ws` 연결과 `GET /api/world/**`, `GET /api/recalls`의 CORS를 허용한다. 쓰기 API는 열지 않는다.
- 클라이언트 가상 시각 = 마지막 `CLOCK`의 `simTime` + (경과 실제 초 × 배속)시간. 다음 `CLOCK`이 오면 그 값으로 맞춘다. 더하는 값은 1시간을 넘지 않는다(스텝이 밀려 다음 `CLOCK`이 늦어도 화면 시계가 서버를 앞질렀다가 되돌아오지 않게). 배속 0이면 더하지 않으므로 화면 시계가 멈춘다.
- 글꼴(Noto Sans KR)은 `@fontsource` 패키지로 함께 빌드한다(외부 요청 없음). 부품다있소·시뮬레이터 주소는 기본값 `http://localhost:8080`·`http://localhost:8081`이고 빌드 인자 `VITE_PARTFLOW_URL`·`VITE_SIM_URL`로 바꾼다.
- 이벤트는 스냅샷을 받기 전부터 구독해 모아 두었다가, 스냅샷을 적용한 뒤에 순서대로 적용한다(그사이의 이벤트를 놓치지 않게).

### 6.2 장면 구성

| 요소 | 위치(x, z) | 모양 | 상태 표현 |
| --- | --- | --- | --- |
| 다운자동차 공장 | (0, 0) | 박스 16×5×12 + 톱니 지붕 + 굴뚝 + 상태등 | 가동 초록등, 정지 빨간등 깜박임 + 벽 색 변경 |
| 입고 도크 | (0, -6) | 어두운 문 | - |
| 출고장 | (0, 20) | 평판 26×11, 주차칸 7×3 | 리콜 대상 차 아래 빨간 원 |
| 협력사 6곳 | 5.2 표 | 박스 7×3×5 + 고유색 지붕 + 이름표 | 중단 회색 지붕, 불량 발생 빨간 깜박임 6초 |
| 도로 | 협력사 → 도크, 공장 → 출고장 | 폭 2 회색 띠 | - |
| 트럭 | 도로 위 | 노란 캐빈 + 회색 적재함 + 협력사색 띠 | 지연이면 적재함 위 주황 표시 |
| 차 | 공장 출구 (0, 6) → 주차칸 | 둔근 박스 2개 + 바퀴 4개, 색 6종 순환 | 리콜 대상이면 빨간 원 |

- 모델링 파일은 쓰지 않는다. 모두 `BoxGeometry`, `CylinderGeometry`, `RingGeometry`로 만든다.
- 메시는 300개 이하. 주차칸 21칸이 차면 가장 오래된 차를 장면에서 뺀다.
- 주차칸과 차 색은 서버가 준 생산 순번 `seq`로만 정한다: 칸 = `seq % 21`, 색 = `seq % 6`. 새 차는 같은 칸에 있던 차(21대 전)를 밀어낸다. 새로고침해도 같은 차가 같은 칸에 같은 색으로 보인다.
- 이름표는 캔버스 텍스처 Sprite(Noto Sans KR).

### 6.3 화면 조작

- 드래그 회전, 휠·핀치 확대(거리 18–120), 카메라가 땅 아래로 못 가게 기울기 제한.
- 건물 클릭 → 오른쪽 패널: 공장 `GET /api/world/factory`(품목별 재고 · 차 몇 대분인지 · 열린 발주 · 라인 상태), 협력사 `GET /api/world/suppliers/{code}`(납품 횟수 · 지연 횟수 · 최근 LOT 4개 · 통보), 출고장 `GET /api/recalls`.
- 상단 바: 가상 시각, 배속 버튼(0·1·5·20), 생산 누계, 라인 상태.
- 협력사 패널 버튼: “불량 통보”(SUPPLIER\_RECALL\_NOTICE), “24시간 공급 중단”(SUPPLIER\_HALT) → 시뮬레이터 `POST /sim/events`. 불량 통보는 패널에 보이는 최근 LOT 중 가장 최근 것을 `lotNo`로 명시해 보낸다(화면에 보이는 LOT과 통보되는 LOT이 같아야 한다). LOT이 없으면 버튼을 끈다.
- 오른쪽 아래 이벤트 로그: 최근 20개, `가상시각 TYPE {payload 요약}`. `CLOCK`은 매 가상 시간마다 오므로 로그에 넣지 않는다.
- 패널이 열려 있는 동안 `CLOCK`이 아닌 이벤트가 오면 그 패널의 조회 API를 다시 부른다(1초에 한 번 이하). 3D 월드는 패널 값을 직접 고쳐 계산하지 않는다.
- 시뮬레이터에 부탁한 일(배속, 사건)이 실패하면 상단 바에 이유를 5초 동안 보여준다.

패널 API의 값은 이렇게 정한다(응답 예시는 6.7).

- **차 몇 대분**(`vehiclesCovered`): 품목별로 `현재고 ÷ 그 품목을 쓰는 사양 중 가장 큰 대당 소요량`(내림). 어떤 사양을 만들어도 최소 이만큼은 만들 수 있다는 값이다. 어느 사양에도 쓰이지 않는 품목은 `null`.
- **열린 발주**: 상태가 CREATED·SENT·ACKED·SHIPPED·PARTIAL인 발주.
- **납품 횟수**: 그 협력사의 납품 전체 건수. **지연 횟수**: 그중 `eta > need_by`인 건수(`TRUCK_DEPARTED`·스냅샷의 `late`와 같은 기준이고, 지연 통보로 `eta`가 바뀌면 바뀐 값으로 센다).
- **최근 LOT 4개**: 입고 시각이 늦은 순. **통보**: 최근 5건(종류, 기간, 메시지).

### 6.4 이벤트 봉투

```json
{
  "eventId": "0b6f7a5e-3d1c-4c55-9f0e-7a1d2c3b4e5f",
  "type": "TRUCK_DEPARTED",
  "simTime": "2026-12-02T09:00:00",
  "payload": { "deliveryNo": "DLV-SUP-04-0012", "supplierCode": "SUP-04", "itemCode": "P-MTR", "qty": 64, "shippedAt": "2026-12-02T09:00:00", "eta": "2026-12-02T14:00:00", "late": true }
}
```

클라이언트는 `eventId`로 중복을 걸러낸다(최근 500개 기억).

- `eventId`는 방송할 때 만드는 UUID다. `simTime`은 **방송 시점의 업무 시계 값**이다(커밋 직후라 발생 시각과 사실상 같다. 발생 시각이 중요한 이벤트는 payload에 따로 담는다: `shippedAt`, `producedAt`).
- 방송은 트랜잭션이 커밋된 뒤에만 한다. 롤백된 요청은 이벤트를 내지 않는다.
- **순서는 보장하지 않는다.** 이벤트는 각자의 트랜잭션이 커밋될 때 나가므로, 정각의 `POST /api/sim/clock`에서 MRP가 돌면 자동 발주의 `PO_SENT`와 `CLOCK`의 순서는 정해져 있지 않다.
- **방송 실패**: 이미 커밋된 뒤라 되돌리지 않는다. ERROR 로그만 남기고 API 응답은 정상으로 준다. 이벤트를 저장하거나 다시 보내지 않으며, 놓친 이벤트는 3D가 재연결 때 스냅샷으로 복구한다(6.1).
- payload가 없는 이벤트(`LINE_RESUMED`)는 빈 객체 `{}`를 보낸다.

### 6.5 이벤트 목록

| type | payload | 3D 동작 |
| --- | --- | --- |
| CLOCK | `simTime, speed` | 시계·보간 기준 갱신 |
| PO\_SENT | `poNo, supplierCode, itemCode, qty, needBy` | 로그만 |
| TRUCK\_DEPARTED | `deliveryNo, supplierCode, itemCode, qty, shippedAt, eta, late`(`late` = `eta > need_by`) | 트럭 생성, `(지금 − shippedAt)/(eta − shippedAt)` 비율로 도크까지 이동 |
| DELIVERY\_DELAYED | `deliveryNo, eta, late` | 해당 트럭의 eta 갱신, 지연이면 주황 표시 |
| GOODS\_RECEIVED | `grNo, deliveryNo, lotNo, itemCode, passQty, failQty, onHandQty` | 트럭 하역 0.6시간 후 복귀·삭제, 공장 패널 갱신 |
| CAR\_PRODUCED | `vin, seq, specCode, planNo, producedAt, recall`(`seq` = 전체 생산 순번, 1부터) | 출구에서 차 생성, 1.5시간 동안 주차칸(`seq % 21`)으로 이동. 생산 누계는 받은 `seq` 중 가장 큰 값 |
| LINE\_STOPPED | `reason, missing[{itemCode, required, available}]` | 공장 빨간색, 상단 바 “라인 정지” |
| LINE\_RESUMED | `-` | 공장 원래 색 |
| QUALITY\_ISSUE | `issueNo, lotNo, supplierCode, source, affectedCount, affectedVins[]` | 협력사 깜박임, 해당 VIN 차에 빨간 원. 그 LOT의 의심 표시는 지운다(이슈 이력이 생기면 의심 LOT이 아니다) |
| QUALITY\_ISSUE\_CLOSED | `issueNo, lotNo, disposition, affectedVins[]` | RELEASE면 해당 VIN 차의 빨간 원 제거, SCRAP이면 유지 |
| QUALITY\_SUSPECT | `lotNo, supplierCode, claimCount` | 협력사 위 느낌표 아이콘, 로그 강조 |
| SUPPLIER\_NOTICE | `supplierCode, type, fromAt, toAt` | HALT 회색, RESUME 원래 색, DELAY 로그 |
| ERP\_SENT | `outboxId, eventType, idempotencyKey` | 로그만 |
| ERP\_FAILED | `outboxId, eventType, retryCount, lastError` | 로그 빨간색 |
| KPI | `mode, seed, revenue, lineStopHours, avgInventoryValue, recallCount, profit` | 실적 보드 갱신(FR-KPI-12). 가상 1시간마다 오므로 이벤트 로그에는 넣지 않는다 |

### 6.6 스냅샷 `GET /api/world/snapshot`

```json
{
  "simTime": "2026-12-02T09:20:00", "speed": 5,
  "line": { "status": "RUNNING", "reason": null },
  "producedTotal": 37,
  "suppliers": [ { "code": "SUP-04", "name": "동아전장", "status": "ACTIVE" } ],
  "inTransit": [ { "deliveryNo": "DLV-SUP-04-0012", "supplierCode": "SUP-04", "shippedAt": "2026-12-02T09:00:00", "eta": "2026-12-02T14:00:00", "late": true } ],
  "recentVehicles": [ { "vin": "KDA1S000037", "seq": 37, "specCode": "DA1-STD", "producedAt": "2026-12-02T09:00:00", "recall": false } ],
  "openIssues": [ { "issueNo": "QI-261202-001", "lotNo": "MTR-261201-002", "supplierCode": "SUP-04" } ],
  "suspects": [ { "lotNo": "TIR-261204-001", "supplierCode": "SUP-05", "claimCount": 3 } ],
  "kpi": { "mode": "PARTFLOW", "seed": 42, "revenue": 1216000000, "lineStopHours": 3.5, "avgInventoryValue": 51200000, "recallCount": 8, "profit": 148300000 }
}
```

`recentVehicles`는 최근 21대다. `kpi`는 시뮬레이터가 마지막으로 보낸 실적(FR-KPI-12)이고, 받은 적이 없으면 `null`이다.
`seq`는 전체 생산 순번이다(1부터, VIN의 순번과 같고 `CAR_PRODUCED`의 `seq`와 같은 값). `suspects`는 의심 LOT 조회(`GET /api/quality/suspects`, FR-QA-04)와 같은 로직의 결과다. 3D는 의심 LOT이 하나라도 있는 협력사 위에 느낌표를 띄운다.

스냅샷으로 복원되지 않는 것: 이벤트 로그와 협력사의 6초 깜박임(순간 표시다), 입고 뒤 하역·복귀 중인 트럭(`inTransit`은 IN\_TRANSIT인 납품만 담는다). 의심 표시는 168시간 창을 벗어나면 서버 목록에서 빠지므로, 새로고침하면 그때의 목록으로 맞춰진다.

`recentVehicles`는 생산 시각이 늦은 순이다. `inTransit`은 상태가 IN\_TRANSIT인 납품, `openIssues`는 OPEN인 품질 이슈, `suppliers`는 전체 협력사(코드 순)다. `recall`은 `/api/recalls`와 같은 기준(FR-TRC-03)이다.

### 6.7 패널 API

`GET /api/world/factory`

```json
{
  "line": { "status": "RUNNING", "reason": null, "changedAt": "2026-12-01T06:00:00" },
  "items": [ { "itemCode": "P-MTR", "name": "모터", "onHandQty": 10, "vehiclesCovered": 2 } ],
  "openOrders": [ { "poNo": "PO-261202-0001", "supplierCode": "SUP-04", "itemCode": "P-MTR", "qty": 64, "receivedQty": 0, "status": "SENT", "needBy": "2026-12-02T22:00:00", "late": false } ]
}
```

`items`는 재고 행이 있는 품목(구매품)을 품목 코드 순으로, `openOrders`는 납기 순으로 준다.

`GET /api/world/suppliers/{code}` (없는 코드는 404 `NOT_FOUND`)

```json
{
  "code": "SUP-04", "name": "동아전장", "status": "ACTIVE",
  "deliveryCount": 12, "lateCount": 3,
  "recentLots": [ { "lotNo": "MTR-261202-001", "itemCode": "P-MTR", "receivedQty": 64, "remainingQty": 60, "status": "AVAILABLE", "receivedAt": "2026-12-02T14:00:00" } ],
  "notices": [ { "type": "HALT", "fromAt": "2026-12-02T09:00:00", "toAt": "2026-12-03T09:00:00", "message": "설비 점검" } ]
}
```

## 7. REST API

부품다있소는 `http://localhost:8080`, 가상 ERP는 `http://localhost:8082`다. 요청·응답은 JSON, 필드는 camelCase, 날짜는 시간대 없는 ISO-8601(`2026-12-02T09:00:00`, 가상 시각)이다. 목록은 `?page=0&size=20`(최대 200) 페이징을 쓰고, springdoc으로 `/swagger-ui.html`을 제공한다. 시뮬레이터의 호출에는 `X-Sim-Time` 헤더가 붙는다(FR-CLK-04).

### 7.1 부품다있소 API

| 영역 | Method | Path | 호출자 | 요구사항 |
| --- | --- | --- | --- | --- |
| 시계 | POST | `/api/sim/clock` | 시뮬레이터 | FR-CLK-01 |
| 시계 | POST | `/api/sim/kpi` | 시뮬레이터 | FR-KPI-12 (M9) |
| 마스터 | GET·POST | `/api/items` | 관리자 | FR-BOM-01 |
| 마스터 | PUT·DELETE | `/api/items/{itemCode}` | 관리자 | FR-BOM-01 |
| 마스터 | GET | `/api/suppliers`, `/api/specs` | 관리자 | - |
| BOM | POST | `/api/boms` | 관리자 | FR-BOM-02·03 |
| BOM | PUT·DELETE | `/api/boms/{id}` | 관리자 | FR-BOM-02·07 |
| BOM | GET | `/api/boms/{itemCode}/explode?spec=&date=` | 관리자 | FR-BOM-04 |
| BOM | GET | `/api/boms/{itemCode}/where-used` | 관리자 | FR-BOM-05 |
| 계획 | POST | `/api/production-plans` | 시뮬레이터(딜러) | FR-SIM-10 (M2에서 구현) |
| 계획 | GET | `/api/production-plans?status=` | 관리자 | - |
| MRP | POST | `/api/mrp/runs` | 관리자 | FR-MRP-01 |
| MRP | GET | `/api/mrp/runs`, `/api/mrp/runs/{runNo}/results` | 관리자 | FR-MRP-07 |
| 발주 | GET | `/api/purchase-orders?status=&itemCode=` | 관리자 | - |
| 발주 | GET | `/api/suppliers/{code}/purchase-orders?status=` | 협력사 | FR-PO-01 |
| 발주 | POST | `/api/purchase-orders/{poNo}/ack` | 협력사 | FR-PO-02 |
| 발주 | POST | `/api/purchase-orders` | 관리자·시뮬레이터(BASELINE) | FR-PO-03 |
| 발주 | POST | `/api/purchase-orders/{poNo}/send` | 관리자·시뮬레이터(BASELINE) | FR-PO-04 |
| 발주 | POST | `/api/purchase-orders/{poNo}/cancel` | 관리자 | FR-PO-05 |
| 납품 | POST | `/api/deliveries` | 협력사 | FR-DLV-01 |
| 납품 | POST | `/api/deliveries/{deliveryNo}/delay` | 물류 | FR-DLV-02 |
| 입고 | POST | `/api/goods-receipts` | 물류·검사 | FR-GR-01·02 |
| 재고 | GET | `/api/inventory`, `/api/lots?itemCode=&status=` | 관리자 | - |
| 재고 | GET | `/api/inventory/usage?from=&to=` | 시뮬레이터(BASELINE) | FR-KPI-01 |
| 생산 | POST | `/api/vehicles` | 생산 라인 | FR-PRD-01\~04 |
| 생산 | GET | `/api/line-status` | 관리자 | - |
| 추적 | GET | `/api/trace/lots/{lotNo}/vehicles` | 품질 | FR-TRC-01 |
| 추적 | GET | `/api/trace/vehicles/{vin}/lots` | 품질 | FR-TRC-02 |
| 추적 | GET | `/api/trace/items/{itemCode}/vehicles?from=&to=` | 시뮬레이터(BASELINE) | FR-KPI-02 (M9) |
| 품질 | POST·GET | `/api/quality-issues` | 품질·협력사 | FR-QA-01 |
| 품질 | POST | `/api/quality-issues/{issueNo}/close` | 품질 | FR-QA-03 |
| 품질 | GET | `/api/quality/suspects` | 품질 담당자 | FR-QA-04 |
| 품질 | GET | `/api/recalls` | 품질·3D | FR-TRC-03 |
| 품질 | POST | `/api/service-claims` | 정비소 | FR-QA-02 |
| 협력사 | POST | `/api/suppliers/{code}/notices` | 협력사 | FR-SUP-01 |
| 연계 | GET | `/api/interfaces/outbox?status=`, `/api/interfaces/summary` | 관리자 | FR-ERP-05 |
| 연계 | POST | `/api/interfaces/outbox/{id}/retry` | 관리자 | FR-ERP-05 |
| 3D | GET | `/api/world/snapshot`, `/api/world/factory`, `/api/world/suppliers/{code}` | 3D 월드 | 6장 |
| 개발 | POST | `/api/admin/reset` | 시뮬레이터 | local 프로필에서만 노출 |
| 실시간 | WS | `/ws` (STOMP), 구독 `/topic/world` | 3D 월드 | 6.4 |

### 7.2 주요 요청·응답

```http
POST /api/vehicles
{ "specCode": "DA1-STD" }      (specCode는 생략 가능. 생략하면 서버가 계획을 고른다)

201 Created
{ "vin": "KDA1S000038", "specCode": "DA1-STD", "planNo": "PP-261202-003", "producedAt": "2026-12-02T10:00:00",
  "lots": [ { "itemCode": "P-BLT", "lotNo": "BLT-261201-001", "qty": 30 },
            { "itemCode": "P-BLT", "lotNo": "BLT-261202-001", "qty": 30 } ] }

409 Conflict
{ "code": "INSUFFICIENT_STOCK", "message": "부품이 부족합니다",
  "details": { "missing": [ { "itemCode": "P-MTR", "required": 4, "available": 1 } ] } }
```

```http
POST /api/goods-receipts
{ "deliveryNo": "DLV-SUP-04-0012", "passQty": 62, "failQty": 2 }

201 Created   (같은 deliveryNo 재요청이면 200 OK + 같은 본문)
{ "grNo": "GR-261202-0007", "lotNo": "MTR-261202-001", "passQty": 62, "failQty": 2,
  "poNo": "PO-261201-0004", "poStatus": "PARTIAL", "onHandQty": 63 }
```

### 7.3 에러 형식

모든 에러는 `{ code, message, details }`로 응답한다. `@RestControllerAdvice` 하나에서 처리한다.

| HTTP | code | 상황 |
| --- | --- | --- |
| 400 | `VALIDATION_FAILED` | Bean Validation 실패, `details.fields` |
| 400 | `BOM_CYCLE`, `BOM_TOO_DEEP`, `CLOCK_BACKWARD`, `QTY_MISMATCH` | 업무 규칙 위반 |
| 404 | `NOT_FOUND` | 코드·번호가 없음 |
| 409 | `INVALID_STATE` | 허용되지 않은 상태 전이 |
| 409 | `INSUFFICIENT_STOCK`, `NO_OPEN_PLAN` | 생산 불가 |
| 409 | `MRP_RUNNING`, `ITEM_IN_USE`, `BOM_OVERLAP`, `ISSUE_ALREADY_OPEN` | 충돌 |
| 409 | `DUPLICATE_CODE` | 품목·협력사·사양 코드 중복. `details`에 `field`(필드명)와 `value`(값) |
| 409 | `ITEM_INACTIVE` | 비활성 품목을 BOM의 부모나 자식으로 등록하거나 발주. `details.itemCode` |
| 409 | `ITEM_NOT_ORDERABLE` | BUY 품목이 아니거나 기본 협력사·단가가 없어 발주할 수 없음(요청 형식이 아니라 데이터 상태 문제). `details.itemCode` |
| 409 | `IDEMPOTENCY_CONFLICT` | 같은 `deliveryNo`로 다시 왔는데 핵심 값이 기존 건과 다름(납품은 `poNo`·`qty`, 입고는 `passQty`·`failQty`) |
| 503 | `CONCURRENCY_RETRY_EXHAUSTED` | 낙관적 락 재시도 3회 실패(낙관적 락 전략으로 비교 측정할 때만 발생) |

| 503 | `LOCK_CONFLICT` | 낙관적 락 전략(`partflow.inventory.lock-strategy=optimistic`, 8.2 비교 측정용)에서 같은 재고를 다른 요청이 먼저 바꿈. 요청은 롤백됐고 다시 보내면 된다. 기본 전략에서는 나오지 않는다 |
| 500 | `INTERNAL_ERROR` | 예상 못 한 서버 오류. 응답에는 예외 메시지와 스택을 넣지 않고 로그에만 남긴다 |

`QTY_MISMATCH`는 입고의 `passQty + failQty ≠ 납품 수량`과 납품의 출하 가능 잔량 초과에 쓴다.

### 7.4 가상 ERP API

| Method | Path | 설명 |
| --- | --- | --- |
| POST | `/erp/api/documents` | 헤더 `Idempotency-Key` 필수. 새 키면 201, 이미 받은 키면 409 `DUPLICATE`(부품다있소는 SENT로 처리) |
| GET | `/erp/api/documents?type=&page=` | 받은 전표 목록 |
| GET | `/erp/api/documents/count` | 키 기준 중복 제거 건수(멱등성 검증용) |
| PUT | `/erp/admin/faults` | `{failRate: 0.0~1.0, mode: "ERROR_500"\|"TIMEOUT", latencyMs: 0~5000, seed}`. 같은 `seed`면 같은 순서로 장애가 난다(재현용) |

장애 주입의 실패 여부는 요청 순번이 아니라 전표 기준으로 정한다: `hash(seed, Idempotency-Key, 그 키의 시도 번호)`를 0~1 값으로 바꿔 `failRate`보다 작으면 실패다. 그래서 병렬로 보내도 같은 시드면 같은 전표가 같은 시도에서 실패한다. 가상 ERP는 키별 시도 횟수를 메모리에 세고, `/erp/admin/faults`로 설정을 바꾸면 횟수를 초기화한다. ERROR\_500은 실패로 정해진 요청을 저장하지 않고 500을 준다. TIMEOUT은 실패로 정해진 요청을 처리(저장 또는 중복 판정)한 뒤 `latencyMs`만큼 늦게 응답한다.

가상 ERP는 `erp` 스키마의 `erp_document(id, idempotency_key UNIQUE, doc_type, payload JSON, received_at)` 하나만 쓴다. 장애 모드가 TIMEOUT이면 저장한 뒤 응답만 늦게 보내, “처리는 됐는데 응답을 못 받은” 상황을 만든다. 이 상황에서도 중복 0건이어야 한다.

## 8. 비기능 요구사항

아래 성능 목표는 처음 정한 기준이다. 측정해 보고 맞지 않으면 개선 전후 수치를 README에 남기고 목표를 조정한다.

### 8.1 테스트

| 종류 | 대상 | 도구 | 기준 |
| --- | --- | --- | --- |
| 단위 | `MrpCalculator`, BOM 순환 검사, LLC 계산, FIFO 배정, 발주 상태 전이, 재시도 간격 | JUnit 5, AssertJ | 서비스 로직 라인 커버리지 80% 이상(JaCoCo로 재서 README에 적는다. 빌드를 실패시키는 조건으로는 걸지 않는다) |
| 통합 | API별 성공·실패 시나리오, Flyway 마이그레이션 | Spring Boot Test, Testcontainers(MySQL 8) | 모든 FR에 최소 1개 |
| 골든 | 3.3 시드로 STD 10대·PRM 5대 MRP | 통합 테스트 | 9.2의 기대값과 정확히 일치 |
| 동시성 | 같은 품목 입고 100건, 같은 사양 생산 100건 동시 요청 | `ExecutorService` + `CountDownLatch` | 100건 모두 성공(기본 비관적 락), 재고 = LOT 잔량 합, 음수 재고 0건, 교착 0건 |
| 연계 | 가상 ERP 실패율 30%에서 Outbox 1,000건. ERROR\_500 모드와 TIMEOUT 모드를 각각 돌린다(장애 시드 고정. TIMEOUT 모드의 `latencyMs`는 전송 타임아웃보다 크게). 같은 시드로 두 번 돌려 FAILED가 된 전표가 같은지도 본다. 테스트는 대기 시간(전송 타임아웃, Relay 주기, 재시도 간격)만 설정으로 줄이고 로직과 재시도 횟수는 기본값 그대로다 | 통합 테스트 + Awaitility | 자동 재시도가 끝난 뒤 FAILED 건을 수동 재처리 API(FR-ERP-05)로 다시 보내 최종 SENT 100%, ERP 중복 저장 0건. FAILED가 됐던 건수를 결과에 기록 |
| 멱등 | 같은 `deliveryNo`로 납품·입고 각 2회 | 통합 테스트 | LOT·재고 한 번만 증가 |

### 8.2 성능 목표

| 항목 | 데이터 규모 | 목표 | 도구 |
| --- | --- | --- | --- |
| BOM 정전개 API | 품목 5만, 깊이 6 | p95 200ms 이하 | k6 |
| MRP 배치 | 품목 1만, 생산계획 1,000건 | 60초 이내 | Spring Batch 메트릭 |
| LOT 정방향 추적 API | `lot_consumption` 100만 행 | 200 RPS에서 p95 100ms 이하 | k6 |
| 차 생산 API | 동시 50 요청 | p95 300ms 이하, 에러율 1% 이하(재고 부족 제외) | k6 |

- 대량 데이터는 `tools/datagen` 모듈(Spring Boot CLI)이 만든다. 품목 수·BOM 깊이·차량 수를 인자로 받고, JDBC batch insert로 넣는다.
- 각 항목은 개선 전후를 비교한다. 예: `WITH RECURSIVE` vs 전체 로드 후 메모리 트리, chunk 100/500/1000, `idx_lc_lot` 인덱스 유무, 재고 낙관적 락 vs 비관적 락(낙관적 락 측정에서는 503을 허용하고 성공률을 기록한다).
- 비교는 설정으로 바꿔 가며 잰다: `partflow.bom.explode-strategy`(`recursive` 기본·`memory`), `partflow.mrp.chunk-size`(기본 500), `partflow.inventory.lock-strategy`(`pessimistic` 기본·`optimistic`). 인덱스 유무는 측정 스크립트가 `idx_lc_lot`을 지웠다가 다시 만든다. `perf/run.sh [bom|mrp|trace|produce|all]`이 측정 전용 MySQL과 부품다있소를 따로 띄워(compose의 데이터를 건드리지 않는다) 데이터 생성 → k6 → 결과 저장(`reports/perf/`)까지 한다.
- 차 생산은 재고 잠금을 쥔 구간의 DB 왕복을 줄인다: 재고 행 잠금·LOT 조회는 품목 묶음으로 한 번씩, `inventory_tx`·`lot_consumption` 기록은 여러 행을 한 문장으로, 차감 문장은 JDBC 배치로 보낸다. 잠금 순서와 결과(선입선출, 이력)는 품목마다 한 건씩 처리할 때와 같다. `perf/run.sh`는 측정 전에 jar를 다시 만든다.
- `tools/datagen`의 인자: `--items`·`--depth`(제품 트리: 가지 2개씩, 맨 아래만 BUY), `--plans`, `--vehicles`·`--vehicles-per-lot`(차 1대에 `lot_consumption` 8행), `--stock-cars`(DA1-STD 생산용 재고와 계획).

### 8.3 관측

- Micrometer + Prometheus: `partflow_mrp_duration_seconds`, `partflow_outbox_pending`, `partflow_outbox_failed`, `partflow_vehicles_produced_total`, `partflow_line_stopped`(0/1), HTTP 요청 지표.
- Grafana 대시보드 JSON을 `infra/grafana/`에 커밋해 `docker compose up`만으로 뜨게 한다.
- 로그는 JSON 형식, 요청마다 `traceId`(MDC). 외부 호출(ERP, 부품다있소)에는 요청·응답 요약과 소요 시간을 남긴다. 지표와 로그는 M9에서 붙인다. JSON 로그는 `logging.structured.format.console`(환경 변수 `LOG_FORMAT`, 기본 `logstash`)로 켜고, 값을 비우면 사람이 읽는 형식으로 돌아간다. `traceId`는 요청 헤더 `X-Trace-Id`가 있으면 그 값을, 없으면 새로 만든 값을 쓰고 응답 헤더로도 돌려준다.

### 8.4 코드 규칙

- 패키지는 기능별: `com.daun.partflow.{master, inventory, bom, mrp, purchase, receiving, production, trace, quality, integration, world, clock, common}`. 각 안에 `api`(Controller·DTO), `application`(Service), `domain`(Entity·규칙), `infra`(Repository·Mapper). 품목·협력사·사양 같은 마스터는 여러 패키지가 함께 쓰므로 `master`에 둔다. 다른 패키지가 `master`에 의존하고, `master`는 다른 업무 패키지에 의존하지 않는다. 재고·LOT·재고 이력(`Inventory`, `Lot`, `InventoryTx`)도 입고·생산·품질·MRP가 함께 쓰므로 `inventory`에 둔다. 납품(`Delivery`)은 발주 상태를 바꾸므로 `purchase`에, 입고는 `receiving`에 둔다.
- DTO는 Java `record`. Entity를 API 응답으로 직접 내보내지 않는다.
- JPA는 마스터·단건 처리, MyBatis는 재귀 전개·MRP 집계·추적 조회. MyBatis XML은 `resources/mapper/`.
- 상태 전이는 Entity 메서드(`purchaseOrder.ship()`)로만 하고, 서비스에서 상태 값을 직접 넣지 않는다.
- 현재 시각은 `BusinessClock`만 쓴다. `LocalDateTime.now()` 직접 호출 금지(실제 시각이 필요한 Outbox·감사 컬럼은 `java.time.Clock` 빈 주입).
- 커밋 메시지는 Conventional Commits(`feat(mrp): …`). 타입·스코프는 영문, 제목과 본문은 한국어로 쓴다. AI 도구 표시(Co-Authored-By 등)는 넣지 않는다.
- 브랜치: `main`(안정) ← `develop`(통합) ← 기능 브랜치(`feat/…`, `fix/…`, `chore/…`, `docs/…`). 기능 브랜치는 `develop`에서 만들어 PR로 `develop`에 머지한다. 마일스톤이 끝나면 `develop`을 PR로 `main`에 머지한다. `main`과 `develop`에 직접 커밋하지 않는다.
- 이슈: 작업을 시작하기 전에 GitHub 이슈를 만든다(할 일과 완료 기준을 적는다). 브랜치 이름에 이슈 번호를 넣고(`feat/15-clock-api`), PR 본문에 `Closes #번호`를 적는다. 기능 PR은 `develop`으로 들어가 이슈가 자동으로 닫히지 않으므로, PR이 머지되면 이슈를 직접 닫는다. 마일스톤 하나에 PR이 여러 개면 PR마다 이슈를 하나씩 만든다.

### 8.5 실행 환경

- `docker compose up` 한 번으로 MySQL, 부품다있소, 시뮬레이터, 가상 ERP, 3D 월드(nginx), Prometheus, Grafana가 뜨어야 한다(최종 상태). 루트의 `compose.yaml`이 `infra/docker-compose.yml`을 include한다. compose에는 마일스톤마다 서비스를 추가한다: M0는 MySQL과 부품다있소 API만, 가상 ERP는 M5, 시뮬레이터는 M7, 3D 월드는 M8, Prometheus·Grafana는 M9.
- Spring Boot는 3.x의 최신 안정 버전을 쓰고 `gradle/libs.versions.toml`에 고정한다.
- docker compose는 `local` 프로필로 띄운다(`db/local` 시드와 `/api/admin/reset` 포함). MySQL은 인스턴스 1개에 스키마 `partflow`·`erp`와 각자의 계정을 만든다.
- 설정은 환경 변수로 바꿀 수 있게 하고, 비밀번호는 `.env`(커밋 금지, `.env.example`만 커밋)에 둔다.
- Spring 설정 파일은 셋으로 나눈다. `application.yml`은 공통 설정과 프로필별 동작(비밀값 없음)을 담고 커밋한다. `application-local.yml`(로컬)과 `application-prod.yml`(운영)은 접속 정보·비밀값을 담고 커밋하지 않는다(`.gitignore`). 필요한 키는 README에 적는다. 이 두 파일은 Docker 이미지에도 넣지 않는다(`.dockerignore`). 테스트와 CI는 프로필 없이 `application.yml`과 환경 변수만으로 돈다.
- 프로필은 `local`과 `prod` 둘이다. `local`만 `db/local` 시드와 `/api/admin/reset`을 쓴다.
- GitHub Actions: PR마다(`develop`·`main` 대상 모두) 빌드 + 테스트(Testcontainers), main 병합 시 이미지 빌드. 배포(CD)는 범위에 없다: 이미지는 빌드만 하고 어디에도 올리거나 배포하지 않는다.

## 9. 개발 순서와 Claude Code 작업 단위

마일스톤은 앞에서부터 하나씩 끝낸다. M5까지가 부품다있소 핵심이고, 시뮬레이터(M7)와 3D(M8)는 그 뒤에 붙인다. 각 마일스톤은 Claude Code 세션 하나(또는 PR 하나)로 다루고, 완료 기준을 테스트로 확인한 뒤 다음으로 넘어간다.

### 9.1 마일스톤

- [x] **M0 저장소·인프라**: Gradle 멀티 모듈 구조(2장, 앱 뼈대 3개), 버전 고정(`libs.versions.toml`), 루트 `compose.yaml` + `infra/docker-compose.yml`(MySQL과 부품다있소 API만, 스키마 2개·계정 2개), Flyway `V1__schema.sql`(3.1, 위치 `db/migration`·`db/local` 분리), Actuator, GitHub Actions. 완료: `docker compose up` 후 `/actuator/health`가 UP, CI 통과.
- [x] **M1 마스터·BOM**: 마스터 엔티티 6개(`Supplier`, `Item`, `ItemSupplier`, `Spec`, `SpecOption`, `Bom`. 나머지 엔티티는 각 마일스톤에서), `V2__seed.sql`(3.3), FR-BOM-01\~07, 에러 형식(7.3), `business_clock`을 읽기만 하는 `BusinessClock`(갱신과 API는 M2). 완료: `DA1-PRM` 정전개에 P-LEA는 있고 P-FAB는 없음, LLC가 FR-BOM-07과 일치, 순환 BOM 등록 시 400.
- [x] **M2 시계·MRP**: `BusinessClock`, FR-CLK-01\~04(`X-Sim-Time` 필터, 시계 트리거 MRP 동기 실행), `MrpCalculator`(테스트 먼저), `mrpJob`, 자동 발주, FAILED 재시작, 생산계획 등록·조회 API, 번호 생성기, `PurchaseOrder`의 생성과 SENT 전환(나머지 전이는 M3), `partflow.mrp.enabled`. 완료: 9.2 골든 테스트 통과.
- [x] **M3 발주·납품·입고**: 발주 상태 전이표(4.4), FR-PO-01\~05(수동 발주·전송·취소 포함), 관리자 발주 조회, 재고·LOT 조회, `inventory` 패키지, FR-DLV-01·02, FR-GR, 멱등 처리. 완료: 입고 동시성 테스트(100건 모두 성공)와 멱등 테스트(8.1) 통과, 불합격이 있는 입고 뒤 보충 납품으로 발주가 PARTIAL → SHIPPED → RECEIVED가 되는 것 확인.
- [x] **M4 생산·추적·품질**: FR-PRD, FR-TRC, FR-QA-01\~04(이슈 종료·의심 LOT 조회 포함), FR-SUP. 완료: 생산 동시성 테스트(100건 모두 성공) 통과, 불량 등록 후 `/api/recalls`가 정방향 추적 결과와 일치, `specCode` 없는 생산이 만들 수 있는 계획을 골라 생산.
- [x] **M5 ERP 연계**: `mock-erp` 앱(compose 서비스 추가), Outbox 적재(4.7), Relay, 재시도, 로그, 수동 재처리(FR-ERP-01\~05, 7.4). 연계 테스트는 부품다있소의 테스트에서만 `mock-erp` 모듈을 참조해 같은 JVM 안에 실제 가상 ERP를 띄워서 한다(운영 코드는 HTTP로만 통신). 완료: 8.1 연계 테스트 통과.
- [x] **M6 이벤트·3D용 API**: STOMP 설정, 커밋 후 발행, 6.5 이벤트 전부(`KPI`만 M9), 스냅샷·공장·협력사 API. 완료: 테스트 STOMP 클라이언트가 입고 1건에 `GOODS_RECEIVED`를 정확히 1번 받음, 롤백된 요청은 이벤트 0개.
- [x] **M7 시뮬레이터**: 5장 전부, 로컬 시드와 `/api/admin/reset`(3.3). 완료 기준은 테스트 세 개다. 시뮬레이터 모듈의 테스트에서만 부품다있소를 같은 JVM에 띄우고(운영 코드는 HTTP로만 통신), 이 테스트 전용 MySQL을 쓴다.
  - 7일 완주: 시드를 고정하고 20배속으로 가상 7일을 완주, `errorCount` 0건. 라인 정지 횟수는 결과에 기록만 한다(난수에 달려 있어 기준으로 삼지 않는다).
  - 정지·복구: 공급 중단을 수동 주입해 `LINE_STOPPED`가 나고, 입고 뒤 `LINE_RESUMED`가 나는 것을 확인.
  - 품질 시나리오(MAX 속도 14일. MAX 속도는 M7에서 만든다): 1일차에 HIDDEN\_DEFECT를 수동 주입하고 `sim.claim.*`으로 고장 확률·발생 시점을 올려, 숨은 불량 → 클레임 → `QUALITY_SUSPECT` → 품질 이슈 등록(FR-SIM-15) → 리콜 목록까지 이어지는 것 확인.
- [x] **M8 3D 월드**: 프로토타입(`docs/prototype/world-3d-prototype.html`)을 Vite + TypeScript로 옮기고 가짜 백엔드를 지운 뒤 6장 이벤트에 연결. 완료: 새로고침해도 스냅샷으로 같은 장면 복원, 업무 로직 코드 0줄.
- [x] **M9 효과 측정(10장)·성능·문서**: BASELINE 모드, `KPI` 이벤트와 `/api/sim/kpi`, 기간 추적 API(FR-KPI-02), 시계열 리포트와 비교 API, `tools/datagen`, `perf/` k6 스크립트, Grafana 대시보드, README(아키텍처 그림, 실행 방법, 8.2 측정 결과, 개선 전후 비교, 시연 영상 링크). 완료 기준:
  - 같은 시드의 두 모드에서 딜러 주문과 사건 기록이 같다(테스트).
  - `compare` 태스크가 시드 10개 × 세 경우 × 30일을 돌려 평균·최소·최대 표와 실행 시간을 낸다.
  - `docker compose up`으로 Prometheus와 Grafana가 뜨고 대시보드에 지표 5개가 보인다.
  - 8.2의 네 항목을 측정해 목표 달성 여부와 개선 전후 수치를 README에 적는다(측정은 개발 PC에서 하고 사양을 함께 적는다. CI에서는 돌리지 않는다).
  - 3D 실적 보드 코드에 계산이 없다(표시 형식만).
  - 시연 영상은 README에 링크 자리만 둔다(직접 찍어 넣는다).

### 9.2 MRP 골든 테스트

조건: 3.3 시드, 열린 발주 없음, 기준 시각 `2026-12-01T06:00`, horizon 72시간, 생산계획 `DA1-STD 10대`와 `DA1-PRM 5대`(둘 다 `due_at 2026-12-03T22:00`). 따라서 `need_by`는 모두 `2026-12-02T22:00`이다.

| 품목 | LLC | 총소요 | 현재고 | 안전재고 | 입고예정 | 순소요 | 발주량 | order\_by |
| --- | --: | --: | --: | --: | --: | --: | --: | --- |
| P-TIR | 1 | 60 | 20 | 8 | 0 | 48 | 48 | 2026-12-02T12:00 |
| P-BLT | 2 | 900 | 150 | 50 | 0 | 800 | 800 | 2026-12-02T16:00 |
| P-FAB | 2 | 20 | 40 | 4 | 0 | 0 | 0 | - |
| P-FRM | 2 | 30 | 6 | 5 | 0 | 29 | 29 | 2026-12-02T10:00 |
| P-LEA | 2 | 10 | 2 | 2 | 0 | 10 | 10 | 2026-12-02T12:00 |
| P-MTR | 2 | 60 | 10 | 8 | 0 | 58 | 58 | 2026-12-02T06:00 |
| P-PNL | 2 | 60 | 12 | 8 | 0 | 56 | 56 | 2026-12-02T08:00 |

- 자동 발주 후 같은 조건으로 다시 돌리면 입고예정이 반영되어 모든 품목의 발주량이 0이어야 한다.
- 기준 시각을 `2026-12-02T09:00`으로 다시 돌리면(발주 없이) P-MTR·P-PNL의 `order_by`는 기준 시각으로 바뀌고 `late = true`이다.

### 9.3 Claude Code로 작업하는 방법

1. 이 문서를 Markdown으로 내보내 저장소의 `docs/requirements.md`에 둔다.
2. 저장소 루트에 아래 `CLAUDE.md`를 둔다.
3. 마일스톤마다 “M2를 진행해줘. 먼저 계획만 보여줘”처럼 요청하고, 계획을 확인한 뒤 구현을 맡긴다.
4. 끝나면 완료 기준 테스트를 직접 돌려 보고, 코드를 읽어 설명할 수 있을 때 커밋한다. 면접에서 설명하지 못하는 코드는 남기지 않는다.

```markdown
# 부품다있소 (코드명 partflow)

다운자동차 부품 BOM·MRP·LOT 추적 시스템. 요구사항은 docs/requirements.md가 기준이다.

## 작업 방식
- 한 번에 마일스톤 하나만 한다(9.1). 시작 전에 관련 FR 번호와 계획을 보여주고 승인을 받는다.
- 계산 로직(MrpCalculator, FIFO 배정, LLC, 재시도 간격)은 실패하는 테스트부터 작성한다.
- 요구사항과 다르게 구현해야 하면 멈추고 이유를 말한다. 문서에 없는 기능은 추가하지 않는다.
- 마일스톤이 끝나면 완료 기준을 어떻게 확인했는지 요약한다.

## 명령어
- 빌드: ./gradlew build
- 테스트: ./gradlew test (Docker 필요, Testcontainers)
- 실행: docker compose up

## 규칙
- 현재 시각은 BusinessClock만 쓴다. LocalDateTime.now() 직접 호출 금지.
- Entity를 API 응답으로 내보내지 않는다. DTO는 record.
- 재고를 직접 수정하는 API를 만들지 않는다. 모든 변동은 inventory_tx를 남긴다.
- 도메인 이벤트는 커밋 후에만 발행한다.
- 시뮬레이터는 부품다있소 DB에 접근하지 않는다. 3D 월드에는 업무 로직을 넣지 않는다.
- .env, application-local.yml, application-prod.yml은 커밋하지 않는다.
- 커밋 메시지는 한국어(Conventional Commits 타입은 영문). AI 도구 표시는 넣지 않는다.
- 브랜치는 develop에서 기능 브랜치를 만들어 PR로 머지한다. main·develop에 직접 커밋하지 않는다. 푸시는 먼저 물어본다.
- 작업 전에 이슈를 만들고(할 일, 완료 기준), 브랜치 이름과 PR에 이슈 번호를 넣는다. PR이 머지되면 이슈를 닫는다.
```

## 10. 효과 측정: 부품다있소가 있을 때와 없을 때

같은 가상 세계를 두 번 돌려 비교한다. 한 번은 담당자가 감으로 발주하고 LOT 기록이 없는 **BASELINE**, 한 번은 부품다있소를 쓰는 **PARTFLOW** 모드다. 딜러 주문·협력사 지연·숨은 불량은 똑같이 일어나고, 발주 방식과 추적 방식만 다르다. BASELINE은 발주 배수를 1.1과 1.3 두 가지로 돌려, 비교 대상은 **BASELINE 1.1 · BASELINE 1.3 · PARTFLOW** 셋이다(기준 방식을 일부러 약하게 잡았다는 의심을 줄이려는 것이다). 모든 금액은 가상 수치이고, 화면·README에 항상 “가상 시뮬레이션 기준”이라고 표시한다.

### 10.1 두 모드의 차이

| 항목 | BASELINE (부품다있소 없음) | PARTFLOW |
| --- | --- | --- |
| 발주 | 시작 시각(화요일)에 한 번, 이후 매주 월요일 06:00, 부품별 지난주 사용량 × 배수(`sim.baseline.order-factor`, 기본 1.1)를 고정 발주(엑셀 방식, 재고는 보지 않는다). 첫 발주의 사용량은 고정 가정(하루 14대 × 7일, STD:PRM = 3:1) | MRP 6시간마다 + 자동 발주 |
| 결품 대응 | 라인이 멈추면 그때 긴급 발주(준비 시간 절반, 긴급 비용 발생) | `late=true` 발주만 긴급 비용 발생 |
| 리콜 범위 | LOT 기록이 없다고 가정: 불량 LOT 입고 시각부터 불량 등록 시각까지 그 부품을 쓴 모든 차 | `lot_consumption`으로 찾은 차만 |
| 부품다있소 설정 | `partflow.mrp.enabled=false` | `true` |

- **FR-KPI-01** 부품다있소에 `partflow.mrp.enabled` 설정을 둔다. BASELINE 모드의 시뮬레이터는 수동 발주 API(FR-PO-03, CREATED로 생성)와 전송 API(FR-PO-04)로 발주한다(둘 다 M3에서 만든다). 지난주 사용량은 `GET /api/inventory/usage?from=&to=`(품목별 `inventory_tx` ISSUE 합계)로 조회한다.
- **FR-KPI-01a** 모드는 `sim.mode`(`PARTFLOW` 기본, `BASELINE`)로 정한다. BASELINE의 시뮬레이터는 시계 응답에 MRP 실행 결과가 담겨 오면(부품다있소가 `partflow.mrp.enabled=true`로 떠 있다는 뜻) 에러로 세고 시계를 멈춘다. 두 방식이 섞인 결과를 내지 않기 위해서다.
- **FR-KPI-01b** BASELINE 정기 발주: 수량 = ⌈지난주 사용량 × 배수⌉(0이면 발주하지 않는다), `needBy` = 발주 시각 + 72시간(모든 협력사의 리드타임보다 길어 `late`가 아니다), `urgent=false`. 첫 발주의 "지난주 사용량"은 사양별 대수(STD 73.5대, PRM 24.5대) × 대당 소요량(`GET /api/boms/{code}/explode`)이다.
- **FR-KPI-01c** BASELINE 긴급 발주: 생산 요청이 `INSUFFICIENT_STOCK`으로 거절돼 라인이 멈추면, 부족한 품목마다 긴급 발주(`urgent=true`, `needBy` = 그 시각)를 낸다. 수량 = ⌈직전 정기 발주의 주간 사용량 ÷ 7 × 다음 정기 발주까지 남은 일수(올림, 최소 1)⌉. 같은 품목의 긴급 발주가 아직 입고되지 않았으면 또 내지 않는다. 협력사는 `urgent` 발주의 준비 시간을 절반(올림)으로 줄인다(두 모드 공통이지만 PARTFLOW는 `urgent` 발주를 내지 않는다).
- **FR-KPI-01d** 리콜 범위: 품질 이슈가 등록될 때마다 시뮬레이터가 리콜 대상 차를 다시 센다. PARTFLOW는 `GET /api/recalls`의 대상 수(LOT 추적 결과), BASELINE은 이슈가 걸린 LOT마다 `[LOT 입고 시각, 이슈 등록 시각]`에 그 품목을 쓴 차(FR-KPI-02)의 합집합이다. LOT 입고 시각은 시뮬레이터가 입고 때 기억해 둔 값이고, 초기 재고 LOT은 시작일 00:00이다. BASELINE에서도 부품다있소는 평소처럼 LOT 단위로 리콜을 표시하지만, KPI에는 쓰지 않는다(LOT 기록이 없다고 가정한 값만 쓴다).
- **FR-KPI-02** 기간 기준 추적 API `GET /api/trace/items/{itemCode}/vehicles?from=&to=`를 추가한다(M9). BASELINE의 리콜 범위 계산에 쓴다. 생산 시각이 `from` 이상 `to` 이하이고 그 품목이 들어간 차를 생산 순으로 준다: `{itemCode, from, to, count, vins}`(`vins`는 최대 5,000개). 없는 품목은 404, 기간이 거꾸로면 400. 사용량 조회(`GET /api/inventory/usage`)는 `from` 이상 `to` 미만의 ISSUE 합계를 `[{itemCode, qty}]`로 주고, 출고가 없는 품목은 뺀다. `from ≥ to`면 400.
- **FR-KPI-03** 공정한 비교를 위해 시뮬레이터의 난수는 에이전트별로 따로 둔다(FR-SIM-04). 발주 횟수가 달라도 딜러 주문·사건·고장은 두 모드에서 같아야 한다.
- **FR-KPI-04** 헤드리스 실행: `--sim.mode=BASELINE --sim.days=30 --sim.speed=MAX`. MAX는 실제 대기 없이 최대한 빨리 돌린다(MAX 속도 자체는 FR-SIM-01로 M7에서 만들고, 모드 전환과 헤드리스 비교 실행은 M9). 각 실행 전에 `POST /sim/reset`으로 부품다있소를 초기화한다.
- **FR-KPI-05** 시드 10개(기본 시드 42부터 51까지)로 세 경우(BASELINE 1.1, BASELINE 1.3, PARTFLOW)를 10회씩 돌려 평균과 최소·최대를 낸다. 좋은 결과 하나만 골라 보여주지 않는다.

### 10.2 지표

| KPI | 정의 | 돈으로 환산 |
| --- | --- | --- |
| 출고 대수 | 기간 안에 생산 완료된 차 | 매출 = Σ 사양별 판매가 |
| 라인 정지 시간 | 가동 시간(06–22시) 중 STOPPED였던 시간 합 | 고정비 손실 + 못 만든 대수 × 공헌이익 |
| 납기 준수율 | `due_at`까지 DONE이 된 계획 비율 | - |
| 평균 재고 금액 | 매 가상 정각 Σ(재고 × 단가)의 평균 | 재고 유지비 = 평균 × 연 20% × 일수/365 |
| 긴급 발주 | 긴급으로 나간 발주 건수 | 건수 × 긴급 비용 |
| 리콜 범위 | 불량 LOT 1건당 리콜 대상 차 | 대수 × 대당 리콜 비용 |
| **이익 기여(핵심)** | Σ 공헌이익 − (고정비 손실 + 재고 유지비 + 긴급 비용 + 리콜 비용) | 두 모드의 차이가 “부품다있소 덕분에 더 번 돈” |

세는 방법은 이렇게 정한다. 모두 시뮬레이터가 계산한다(부품다있소와 3D 월드는 계산하지 않는다).

- **이익 기여의 이중 계산 방지**: 못 만든 차의 공헌이익은 Σ 공헌이익이 줄어드는 것으로 이미 반영된다. 그래서 "못 만든 대수 × 공헌이익"은 이익 기여에서 다시 빼지 않고 **참고 수치**(`lostVehicles`, `lostContribution`)로만 낸다. 라인 정지의 손실로 이익 기여에서 빼는 것은 고정비 손실뿐이다.
- **못 만든 대수** = 라인 정지 시간 × 시간당 생산 능력(60 ÷ `sim.line.takt-minutes`). 참고용 공헌이익 환산에는 STD와 PRM의 3:1 가중 평균을 쓴다.
- **라인 정지 시간**: 생산 요청이 처음 `INSUFFICIENT_STOCK`으로 거절된 시각부터 다음에 성공한 시각까지를, 가동 시간(06–22시)과 겹치는 부분만 더한다. 생산 요청이 15분마다 다시 가므로 15분 단위로 잡힌다.
- **납기 준수율**: 납기가 지난 계획 가운데, 계획 수량의 마지막 차가 `due_at` 이전에 나온 계획의 비율. 시뮬레이터가 자기가 넣은 계획과 생산 응답의 `planNo`로 센다.
- **평균 재고 금액**: 매 가상 정각에 `GET /api/inventory`의 재고 × `sim.economics`의 부품 단가를 더한 값의 평균.
- **긴급 발주**: 협력사가 확인(ACK)한 발주 가운데 `urgent`이거나 `late`인 건수. PARTFLOW는 `late`, BASELINE은 `urgent`(긴급 발주는 `needBy`가 지금이라 `late`이기도 하다. 한 번만 센다).
- **리콜 범위**: FR-KPI-01d의 대상 차 수. "불량 LOT 1건당"은 대상 차 수 ÷ 등록된 품질 이슈 수다.

### 10.3 가상 경제 값 (`sim.economics.*`)

| 항목 | 기본값 |
| --- | --: |
| 판매가 DA1-STD / DA1-PRM | 3,200만 원 / 3,900만 원 |
| 대당 공헌이익 STD / PRM | 450만 원 / 600만 원 |
| 라인 정지 고정비 손실 | 시간당 300만 원 |
| 재고 유지비율 | 연 20% |
| 긴급 발주 비용 | 건당 80만 원 |
| 리콜 비용 | 대당 120만 원 |
| 시간당 생산 능력(못 만든 대수 환산용) | 60 ÷ `sim.line.takt-minutes` = 1대 |
| 부품 단가(`item_supplier.unit_price`) | FRM 15만, FAB 8만, LEA 25만, PNL 12만, MTR 6만, TIR 15만, BLT 200원 |

### 10.4 결과 보여주기

- **FR-KPI-10** 시뮬레이터는 KPI를 가상 1시간 단위 시계열로 기록한다. `sim.report.dir`(기본 `reports`)을 주고 `sim.stop-at`에 도달하면 `reports/{이름}-{seed}.json`에 저장한다. 이름은 `PARTFLOW`, `BASELINE`(배수 1.1), `BASELINE-1.3`처럼 배수가 기본값이 아니면 뒤에 붙인다. 리포트에는 `mode, orderFactor, seed, startTime, endTime, generatedAt(실제 날짜), commit(커밋 번호), economics, final(누적 KPI), series(시각별 KPI)`를 담는다. `GET /sim/report?mode=`는 현재 실행의 누적 KPI를 준다(`mode`가 현재 모드와 다르면 404).
- **FR-KPI-10a** `GET /sim/report/compare?at={simTime}`은 그 가상 시각의 두 모드 값과 차이를 준다(차이와 어느 쪽이 유리한지는 시뮬레이터가 계산한다): `{at, seed, baseline: {generatedAt, commit, orderFactor, kpi}, partflow: {kpi}, diff: [{metric, baseline, partflow, diff, better}]}`. `better`는 `PARTFLOW`·`BASELINE`·`SAME`이다(매출과 이익 기여는 클수록, 정지 시간·재고 금액·리콜 대상은 작을수록 유리). PARTFLOW 쪽은 현재 실행의 값, BASELINE 쪽은 저장된 리포트(같은 시드, 배수 1.1)의 그 시각 값이다. 리포트는 `sim.report.dir`에서 먼저 찾고, 없으면 시뮬레이터에 동봉한 것(`baseline/BASELINE-{seed}.json`)을 쓴다. 같은 시드의 리포트가 없으면 404 `BASELINE_REPORT_NOT_FOUND`, `at`이 리포트의 끝 시각보다 늦으면 409 `REPORT_RANGE_EXCEEDED`, 현재 실행이 PARTFLOW가 아니면 409 `NOT_PARTFLOW_MODE`.
- **FR-KPI-10b** `reports/`는 커밋하지 않는다. 대신 기본 시드(42)의 30일 BASELINE 리포트 하나를 시뮬레이터 리소스(`apps/simulator/src/main/resources/baseline/`)에 넣어, 저장소를 처음 받은 사람도 비교 버튼을 쓸 수 있게 한다. 다른 시드로 돌리면 "리포트 없음"으로 나온다. 동봉 리포트는 M9의 마지막 단계에서 최종 코드로 다시 만들어 넣는다(리포트의 `generatedAt`, `commit`으로 언제 어떤 코드로 만들었는지 알 수 있다).
- **FR-KPI-11** `./gradlew compare -Pseeds=42-51 -Pdays=30`이(기본값이 시드 42~51, 30일이다. `-Pbundle`을 붙이면 기본 시드의 BASELINE 리포트를 동봉 위치에 다시 넣는다) 세 경우(BASELINE 1.1, BASELINE 1.3, PARTFLOW)를 시드별로 돌리고 `reports/compare.md`를 만든다: KPI별 세 경우의 평균(최소~최대), PARTFLOW와 BASELINE 1.1의 차이, 그리고 전체 실행에 걸린 실제 시간. 이 표를 README에 그대로 붙이고, 표 바로 위에 기준 방식의 가정(주 1회 발주, 배수, LOT 기록 없음)을 적는다. 이 태스크는 완주 테스트처럼 부품다있소 두 개(MRP 켠 것, 끈 것)와 테스트용 MySQL을 같은 JVM에 띄워 HTTP로 붙인다(Docker 필요). 오래 걸려서 CI에서는 돌리지 않는다.
- **FR-KPI-12** 3D 월드 오른쪽 위에 **실적 보드**를 둔다: 누적 매출, 라인 정지 시간, 평균 재고 금액, 리콜 대상, 이익 기여, 그리고 “가상 시뮬레이션 기준” 표시. 시뮬레이터가 가상 정각마다 부품다있소 `POST /api/sim/kpi`로 보내고(204), 부품다있소는 `KPI` 이벤트로 방송한다(3D는 계산하지 않음). 부품다있소는 이 값을 DB에 두지 않고 마지막 값만 메모리에 두었다가 스냅샷의 `kpi`로 준다(새로고침해도 보드가 복원된다. 받은 적이 없으면 `null`, `/api/admin/reset` 때 비운다). `mode`는 `PARTFLOW`·`BASELINE`만 받고, 음수 금액(이익 기여 제외)은 400이다.
- **FR-KPI-13** 실적 보드의 “부품다있소 없었다면?” 버튼은 `GET /sim/report/compare?at=`으로 저장된 BASELINE 리포트(같은 시드·같은 가상 시각)의 값과 차이를 받아 나란히 보여준다. 3D 월드는 받은 숫자를 표시만 한다(억 원 단위 표기 같은 표시 형식은 허용). 차이는 색만이 아니라 “+1.2억 원, 부품다있소 유리”처럼 글로도 쓴다(어느 쪽이 유리한지는 응답의 `better`를 그대로 쓴다). 보드에 **기준 리포트 생성일**(`baseline.generatedAt`)을 표시한다. 리포트가 없거나 범위를 넘으면 그 이유를 글로 보여준다.
- **FR-KPI-14** 결과가 기대와 다르면(예: 재고 금액은 부품다있소가 더 높음) 숨기지 않고 README에 이유와 함께 적는다. 면접에서는 이 부분이 더 좋은 이야깃거리다.
