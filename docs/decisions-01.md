# 결정 사항 01 — 요구사항 질문 목록에 대한 답

이 문서의 결정은 `docs/requirements.md`보다 우선한다. 반영 후에는 requirements.md가 다시 유일한 기준이다.

## A. 모순

**A1. 연계 테스트 SENT 100%**
재시도 한도 5회는 그대로 둔다(FAILED 경로를 보여주기 위해). 테스트 기준을 바꾼다: 자동 재시도가 끝난 뒤 FAILED 건을 수동 재처리 API로 다시 보내고, 최종 SENT 100% · ERP 중복 저장 0건을 검증한다. FAILED가 된 건수는 결과에 기록한다. 가상 ERP의 장애 주입은 시드를 받아 재현 가능하게 한다.

**A2. 난수 구조**
처음부터 에이전트별 `Random`으로 만든다. 마스터 시드(`sim.random-seed`)에서 에이전트 이름으로 파생한다. FR-SIM-04를 이 내용으로 고친다.

**A3. 발주 상태 전이표**

| 현재 | 다음 | 계기 |
| --- | --- | --- |
| CREATED | SENT, CANCELED | 발주 전송, 취소 |
| SENT | ACKED, CANCELED | 협력사 확인, 취소 |
| ACKED | SHIPPED | 납품 등록 |
| SHIPPED | PARTIAL, RECEIVED | 입고 (잔량 있음 / 없음) |
| PARTIAL | SHIPPED, RECEIVED | 보충 납품 등록, 입고로 잔량 0 |

**A4. 불합격 수량과 발주 잔량**
`received_qty`에는 합격 수량만 더한다. 불합격분은 협력사가 다시 보낸다: 시뮬레이터 협력사는 SENT 외에 PARTIAL 발주도 조회해, 출하 가능 잔량(B1)이 있으면 준비 시간의 절반 뒤에 보충 납품한다.

**A5. 품질 이슈 등록 주체**
시뮬레이터에 "품질 담당자" 에이전트를 둔다. 부품다있소에 `GET /api/quality/suspects`(최근 168시간 클레임 3건 이상이고 열린 이슈가 없는 LOT)를 추가한다. 품질 담당자는 가상 정각마다 조회하고, 발견 24시간(가상) 뒤 `POST /api/quality-issues`(source `SERVICE_CLAIM`)로 등록한다. 두 모드 모두 같게 동작한다.

**A6. M7 완료 기준**
둘로 나눈다.
- 기본: 20배속 가상 7일 무오류 완주, 라인 정지 1회 이상 발생·복구.
- 품질 시나리오(별도 테스트, MAX 모드 14일): 1일차에 HIDDEN_DEFECT를 수동 주입하고, 고장 확률·발생 시점을 설정(`sim.claim.*`)으로 올려 숨은 불량 → 클레임 → QUALITY_SUSPECT → 품질 이슈 등록 → 리콜 목록까지 확인한다.

**A7. 배속과 MRP**
재현성을 우선한다.
- 시뮬레이터는 가상 1시간 단위 스텝으로 진행한다. 한 스텝의 모든 호출이 응답을 받은 뒤 다음 스텝으로 간다. 처리가 못 따라가면 실제 속도가 느려질 뿐이다(배속은 상한). MAX는 대기 없이 스텝을 반복한다.
- `POST /api/sim/clock`은 MRP 경계를 넘으면 MRP를 **동기로** 실행한 뒤 응답한다(FR-CLK-03 수정).
- 수동 실행과 겹쳐 409가 나면 시계 트리거 쪽은 건너뛰고 로그를 남긴다.

**A8. 10장 추가분**
아직 코드가 없으므로 스키마는 V1에 넣는다: `purchase_order.urgent`, `purchase_order.late`(BOOLEAN). `POST /api/purchase-orders`와 `POST /api/purchase-orders/{poNo}/send`는 M3에서 만든다. KPI 이벤트, `/api/sim/kpi`, 기간 추적 API는 M9에서 만든다. 6.5와 7.1 표에 모두 추가한다.

**A9. 차이 계산 주체**
시뮬레이터가 계산한다. 리포트는 가상 1시간 단위 시계열로 저장한다. `GET /sim/report/compare?at={simTime}`이 두 모드의 값과 차이를 준다. 3D 월드는 받은 숫자를 표시만 한다(억 원 단위 표기 같은 표시 형식은 허용).

## B. 애매

**B1. 발주 잔량**
출하 가능 잔량 = `qty − received_qty − 운송 중(IN_TRANSIT) 수량`. 넘으면 400 `QTY_MISMATCH`.

**B2. TRUCK_DEPARTED.late**
서버가 `eta > need_by`로 계산한다.

**B3. LOGISTICS_DELAY**
`POST /api/deliveries/{deliveryNo}/delay` `{newEta}`를 추가한다. 시뮬레이터가 운송 중인 납품마다 호출한다. `DELIVERY_DELAYED` 이벤트(`deliveryNo, eta, late`)를 추가해 3D가 eta를 갱신한다. 이 사건에는 notices를 쓰지 않는다.

**B4. 클레임의 LOT**
요청에 선택 필드 `lotNo`를 둔다. 있으면 그 차에 투입된 LOT인지 검증하고 쓴다. 없으면 그 차·품목의 투입 수량이 가장 많은 LOT, 같으면 먼저 입고된 LOT. 시뮬레이터는 숨은 불량 고장이면 `lotNo`를 보낸다.

**B5. 품질 이슈 종료**
`POST /api/quality-issues/{issueNo}/close` `{disposition: SCRAP | RELEASE}`.
- SCRAP: LOT 잔량 0, DEPLETED.
- RELEASE: LOT을 AVAILABLE로 되돌리고 재고를 복원(`inventory_tx` ADJUST).
- DEPLETED LOT에 등록: 허용. 재고 변동 없음, 상태 그대로.
- 열린 이슈가 이미 있는 LOT에 등록: 409 `ISSUE_ALREADY_OPEN`.

**B6. 동시성**
100건 모두 성공해야 한다. 기본 구현은 `inventory` 행 비관적 락(`SELECT … FOR UPDATE`)으로 입고와 생산을 통일한다. 잠금 순서: inventory(item_id 오름차순) → lot. 낙관적 락 구현은 전략 인터페이스 뒤에 두고 8.2 비교 측정에만 쓴다(이때는 503을 허용하고 성공률을 기록). FR-GR-01의 3번을 이 내용으로 고친다.

**B7. 시각 해상도**
시뮬레이터의 모든 호출에 `X-Sim-Time` 헤더를 붙인다. 부품다있소의 필터가 이 값으로 업무 시계를 전진시킨다(현재보다 이르면 무시). 정각의 `POST /api/sim/clock`은 CLOCK 방송과 MRP 트리거용으로 유지한다.

**B8. MRP 재시작과 발주 전송**
같은 `runNo`의 FAILED 행을 재사용한다(RUNNING으로 바꾸고 기존 `mrp_result`를 지운 뒤 다시 계산). CREATED → SENT는 A8의 `/send` API로 한다.

**B9. MRP 버킷**
단일 버킷은 의도한 단순화다. README에 한계로 적고, 시간대별 버킷은 확장 과제로 둔다. `mrp_result`에는 총소요가 0보다 큰 BUY 품목만 저장한다(발주량 0인 행 포함).

**B10. BASELINE 발주**
- 시작일(2026-12-01)은 화요일이다. 첫 발주는 시작 시각에 한 번, 이후 매주 월요일 06:00.
- 첫 발주의 사용량은 고정 가정: 하루 14대 × 7일, STD:PRM = 3:1.
- 사용량 조회 API `GET /api/inventory/usage?from=&to=`(`inventory_tx` ISSUE 합계)를 추가한다.
- 수동 발주는 CREATED로 만들어지고 `/send`로 SENT가 된다.

**B11. 초기재고의 LOT**
품목당 LOT 1개: `{short_code}-INIT-001`, 기본 협력사, `goods_receipt_id` NULL, `received_at = 2026-12-01T00:00`, `inventory_tx`는 ADJUST(ref_type `INIT`). dev 시드는 이 LOT의 수량을 키운다.

**B12. Relay**
잠금과 전송을 분리한다. 상태에 `SENDING`을, 컬럼에 `locked_until`(실제 시각)을 추가한다.
1. 짧은 트랜잭션: 100건을 `SKIP LOCKED`로 집어 SENDING, `locked_until = now + 30초`.
2. 트랜잭션 밖에서 HTTP 호출.
3. 짧은 트랜잭션: 결과 기록.

`locked_until`이 지난 SENDING 건은 다시 대상이 된다(중복 전송은 멱등키로 막는다). SENT 뒤 취소된 발주는 Outbox `PURCHASE_ORDER_CANCEL`로 ERP에 알린다. 합격 0건인 입고는 전표를 보내지 않는다.

**B13. 라인 사양 선택**
의도가 아니다. `POST /api/vehicles`의 `specCode`를 선택 항목으로 바꾼다. 없으면 서버가 열린 계획을 납기 순으로 훑어 만들 수 있는 첫 계획으로 생산한다. 전부 못 만들 때만 409(가장 이른 계획 기준 `missing`)와 `LINE_STOPPED`. 시뮬레이터는 `specCode` 없이 호출한다.

## C. 사소한 확인

**C1.** `plan_no`는 `PP-yyMMdd-001`, `run_no`는 `MRP-yyMMdd-001`. VIN 순번은 전체 통합.

**C2.** 맞다. MySQL 인스턴스 1개에 스키마 2개(`partflow`, `erp`), 계정도 따로 둔다.

**C3.** `PUT /api/boms/{id}`를 추가한다(`qty_per`, `valid_to`만 수정). 부모·자식·옵션을 바꾸려면 삭제 후 재등록. `DELETE /api/items/{itemCode}`는 비활성화다.

**C4.** 그렇게 한다. Flyway 위치를 `db/migration`과 `db/dev`로 나누고, docker compose는 dev 프로필로 띄운다. 테스트는 `db/dev`를 쓰지 않는다.

**C5.** 구성 그림을 글로 쓰면: 시뮬레이터 → (REST) → 부품다있소 API → (전표) → 가상 ERP, 부품다있소 API → (STOMP) → 3D 월드, 부품다있소 API → MySQL, 3D 월드 → (배속·사건 제어) → 시뮬레이터. 3D 프로토타입은 `docs/prototype/world-3d-prototype.html`에 둔다.

**C6.** `새싹/partflow/`를 새로 만들어 저장소 루트로 쓰고, 요구사항 파일을 `docs/requirements.md`로 옮긴다.

## 추가 결정 (반영 중 발견한 문제 6건과 해석 4건)

앞의 결정과 다른 곳은 이 절이 우선한다(A5의 의심 조건, B12의 배치 크기).

**추가 1. 리콜 대상과 종료 이벤트 (B5 보완)**
리콜 대상 = OPEN 또는 SCRAP으로 종료된 이슈의 LOT이 들어간 차량. RELEASE 종료는 제외한다. `QUALITY_ISSUE_CLOSED` 이벤트(`issueNo, lotNo, disposition, affectedVins`)를 추가하고, 3D는 RELEASE일 때 빨간 원을 지운다.

**추가 2. Relay 배치 (B12 수정)**
한 번에 20건을 집고 10건씩 병렬 전송한다. `locked_until` 30초는 유지한다.

**추가 3. 스텝 안의 순서 (A7·B7 보완)**
정각 작업을 먼저 실행하고 그다음 `POST /api/sim/clock`을 보낸다. MRP 경계는 직전 clock 호출 시각과 비교한다.

**추가 4. MAX 속도 (A6 보완)**
MAX 속도만 M7로 당긴다. 모드 전환과 헤드리스 비교 실행은 M9에 둔다.

**추가 5. 의심 조건 (A5 수정)**
"열린 이슈가 없는 LOT"을 "이슈 이력이 없는 LOT"으로 바꾼다.

**추가 6. 동기 MRP 실패 (A7·B8 보완)**
clock API는 200을 주고 응답에 MRP 결과(`runNo, status`)를 담는다. 실패는 `mrp_run`에만 남긴다. 재시작은 `POST /api/mrp/runs`에 `runNo`를 넣어 호출한다.

**해석 확정**
- SHIPPED 상태의 추가 납품은 허용하지 않는다. 한 발주에 운송 중 납품은 1건이다. 납품 등록은 ACKED·PARTIAL에서만 되고, SHIPPED면 409 `INVALID_STATE`.
- `quality_issue.disposition`·`closed_at` 컬럼, 생산 응답의 `specCode`, 협력사 발주 조회 응답의 `urgent`·`late`·출하 가능 잔량, `KPI` 이벤트 필드 이름, 스텝 간격 `1초 ÷ 배속`은 반영된 그대로 확정한다.

## 추가 결정 2 (M0 이후 작업 방식)

- **프로필과 설정 파일 (C4 수정)**: 프로필 이름을 `dev`에서 `local`로 바꾸고 `prod`를 둔다. Flyway 위치는 `db/migration`과 `db/local`. `application.yml`(공통, 커밋)과 `application-local.yml`·`application-prod.yml`(접속 정보·비밀값, 커밋 금지)로 나눈다.
- **브랜치**: `main` ← `develop` ← 기능 브랜치. 기능 브랜치는 PR로 `develop`에, 마일스톤이 끝나면 `develop`을 PR로 `main`에 머지한다.
- **커밋**: 메시지는 한국어, AI 도구 표시는 넣지 않는다. 푸시는 사용자 확인 후에 한다.
- **CI/CD**: CI(빌드·테스트·이미지 빌드)만 한다. 배포는 범위에 없다.

## 추가 결정 3 (M1 계획)

- **master 패키지**: 품목·협력사·사양은 `bom`이 아니라 `master` 패키지에 둔다. 여러 패키지가 함께 쓰는 데이터라 `bom`에 의존이 몰리지 않게 한다.
- **업무 시계**: M1에서 `business_clock`을 읽기만 하는 `BusinessClock`을 만든다. 갱신과 API는 M2.
- **1행짜리 테이블 초기값**: `business_clock`은 `2026-12-01T06:00`·배속 0, `line_status`는 RUNNING. `/api/admin/reset`도 같은 값으로 복원한다(구현은 해당 마일스톤).
- **시드의 빈 값**: BOM `valid_from`은 `2026-01-01`, FG·ASSY의 `short_code`는 `DA1`·`SEAT`·`DOOR`, `inventory` 행은 BUY 품목 7개만.
- **LLC**: 유효기간·옵션과 관계없이 모든 BOM 행으로 계산한다.
- **엔티티 범위**: M1은 마스터 6개만. 나머지는 각 마일스톤에서 만든다.
- **역전개 응답**: 평면 목록. 같은 품목이 여러 경로로 쓰이면 경로마다 한 행.
- **ENUM 매핑**: `@JdbcTypeCode(SqlTypes.ENUM)`부터 시도하고, 안 되면 멈추고 보고한다.

## 추가 결정 4 (M1 구현 중)

- **코드 중복**: 품목·협력사·사양 코드 중복은 409 `DUPLICATE_CODE`로 통일한다(`details`에 필드명과 값).
- **비활성 품목**: BOM 등록 때 부모나 자식이 비활성 품목이면 409 `ITEM_INACTIVE`.
- **`INTERNAL_ERROR`**: 응답에 예외 메시지와 스택을 넣지 않고 로그에만 남긴다.
- **그대로 확정**: 순환·깊이는 모든 BOM 행으로 판정, 역전개의 `qtyPer`·`optionCode`는 경로의 마지막 연결 값, 품목 수정은 이름·계획 값만.

## 추가 결정 5 (이슈 흐름)

- 작업을 시작하기 전에 GitHub 이슈를 만들고, 끝나면 닫는다.
- 브랜치 이름에 이슈 번호를 넣고 PR 본문에 `Closes #번호`를 적는다. `develop` 대상 PR은 이슈를 자동으로 닫지 않으므로 머지 후 직접 닫는다.
- 이 규칙 이전의 작업(M0, 설정 분리, M1)은 기록용 이슈 #8~#13을 만들어 닫았다.

## 추가 결정 6 (M2 계획)

- **DDL 추가**: `business_clock.last_clock_at`, `number_sequence`, `mrp_run.last_error`, Spring Batch 메타 테이블을 V3·V4 마이그레이션으로 넣는다.
- **로컬 시드 파일**: `V3__seed_local.sql` 대신 반복 마이그레이션 `R__seed_local.sql`(버전 번호 충돌 방지).
- **발주 SENT 때의 연계**: M2는 앱 내부 이벤트만. Outbox 적재는 M5, WebSocket 방송은 M6.
- **`PurchaseOrder`**: M2는 생성과 SENT 전환만, 나머지 전이는 M3.
- **수동 MRP**: 기준 시각은 업무 시계의 현재 시각, 실행 후 201.
- **BOM 전개 기준일**: 기준 시각의 날짜.
- **재시작**: 재시도마다 새 배치 실행으로 등록하되 `mrp_run` 행은 같은 `runNo`를 재사용한다.
- **멈춘 RUNNING 정리**: 앱 시작 때 FAILED로 바꾼다. 단일 인스턴스 전제.
- **경계 판정**: 직전 시각 < 경계 ≤ 이번 시각, 여러 경계를 넘어도 한 번, 첫 직전 시각은 시드 값.
- **`X-Sim-Time` 형식 오류**: 400 `VALIDATION_FAILED`.
- **자동 발주 사전 검사**: 전 품목의 기본 협력사·단가를 먼저 검사. 하나라도 없으면 발주 0건, 실행 FAILED, `last_error`에 품목 코드.
- **`partflow.mrp.enabled`**: M2에서 넣는다.
- **생산계획 API**: M2에서 구현한다.

## 추가 결정 7 (M3 계획)

- **DDL 추가**: `goods_receipt.on_hand_after`(V5).
- **`inventory` 패키지**: `Inventory`, `Lot`, `InventoryTx`를 둔다. `Delivery`는 `purchase`, 입고는 `receiving`.
- **수동 발주**: `order_by`·`late`는 MRP와 같은 규칙. 발주할 수 없는 품목은 409 `ITEM_NOT_ORDERABLE`(요청 형식이 아니라 데이터 상태 문제).
- **조회의 `status`**: 여러 개를 받는다.
- **멱등 재요청**: 핵심 값을 비교한다. 납품은 `poNo`·`qty`, 입고는 `passQty`·`failQty`가 같으면 200 + 같은 본문, 다르면 409 `IDEMPOTENCY_CONFLICT`.
- **동시 중복 요청**: 납품 등록은 발주 행을, 입고는 납품 행을 먼저 잠근 뒤 기존 건을 확인한다.
- **잠금 순서**: delivery → purchase_order → inventory → lot.
- **`inventory` 행**: BUY 품목을 등록할 때 재고 0으로 만든다. 입고는 행이 있다고 보고 잠그기만 한다.
- **합격 0건 입고**: LOT과 `inventory_tx`를 만들지 않는다.
- **납품 지연**: `newEta`는 기존 eta보다 늦어야 한다.
- **연계와 방송**: 앱 내부 이벤트만 발행한다(Outbox는 M5, WebSocket은 M6).
- **낙관적 락 구현**: M9에서 만든다. M3는 전략 인터페이스와 비관적 락만.

## 추가 결정 8 (M4 계획)

- **VIN**: 글자는 사양 코드의 `-` 뒤 첫 글자, 순번은 `number_sequence`.
- **생산 잠금 순서**: inventory(`item_id` 오름차순) → production_plan → lot.
- **재고 부족과 라인**: `specCode`를 지정한 생산이 실패하면 409만 주고 라인 상태는 바꾸지 않는다. `LINE_STOPPED`는 `specCode` 없이 호출했고 열린 계획을 전부 만들 수 없을 때만. 생산에 성공하면 `specCode` 유무와 관계없이 정지 상태였던 라인을 재개한다.
- **라인 정지 "한 번만"**: 별도 트랜잭션에서 RUNNING일 때만 STOPPED로 바꾸고, 실제로 바뀐 경우에만 이벤트.
- **DEPLETED LOT에 걸린 이슈의 종료**: LOT과 재고는 건드리지 않고 이슈만 닫는다.
- **SCRAP의 재고 이력**: 남기지 않는다(격리 때 이미 뺐다).
- **클레임**: `lotNo` 검증 실패는 400. 투입되지 않은 품목의 클레임은 LOT 없이 저장.
- **`QUALITY_SUSPECT`**: 3건 이상이 되는 클레임마다. 이슈 이력이 있는 LOT은 내지 않는다.
- **리콜 목록**: 차량당 한 행, LOT 번호와 이슈 번호 목록 포함.
- **협력사 통보**: HALT → HALTED, RESUME → ACTIVE, DELAY는 기록만. `purchase` 패키지.
- **연계와 방송**: 앱 내부 이벤트만(Outbox는 M5, WebSocket은 M6).

## 추가 결정 9 (M5 계획)

- **연계 테스트의 가상 ERP**: 부품다있소의 테스트에서만 `mock-erp` 모듈을 참조해 같은 JVM 안에 실제 앱을 띄운다. 운영 코드는 서로 모르고 HTTP로만 통신한다.
- **테스트의 시간 값**: 전송 타임아웃, Relay 주기, 재시도 간격을 설정(`partflow.erp.*`)으로 빼고 기본값은 명세 그대로. 1,000건 테스트만 짧은 값으로 돌린다.
- **재시도 간격**: 실패하면 `retry_count`를 먼저 올리고 그 값으로 계산(2·4·8·16초), 5번째 실패에서 FAILED.
- **전표 본문**: `{type, payload}`.
- **이벤트 보강**: 발주·입고 이벤트에 id 추가, MRP 자동 발주는 저장한 뒤에 이벤트 발행.
- **장애 주입**: 실패 여부를 hash(시드, 멱등키, 그 키의 시도 번호)로 정한다. 키별 시도 횟수는 메모리에 세고, 설정을 바꾸면 초기화한다. TIMEOUT 모드 테스트의 `latencyMs`는 전송 타임아웃보다 크게.
- **결과 기록**: 그 행이 아직 SENDING일 때만.
- **수동 재처리**: FAILED가 아니면 409 `INVALID_STATE`.
- **요약 API**: 상태별, 유형×상태별 건수.
- **다른 테스트의 Relay**: 테스트 기본 설정에서는 끄고 연계 테스트에서만 켠다.
- **방송과 지표**: `ERP_SENT`·`ERP_FAILED`는 앱 내부 이벤트만(WebSocket은 M6), 지표는 M9.

## 추가 결정 10 (M6 계획)

- **차 몇 대분**: 품목별 `현재고 ÷ 그 품목을 쓰는 사양 중 가장 큰 대당 소요량`(내림). 쓰는 사양이 없으면 `null`.
- **지연 횟수**: 그 협력사 납품 중 `eta > need_by`인 건수(`late`와 같은 기준). 통보는 최근 5건.
- **봉투의 `simTime`**: 방송 시점의 업무 시계 값.
- **방송 실패**: ERROR 로그만 남기고 API 응답은 정상. 재전송·이벤트 저장은 만들지 않는다(재연결 때 스냅샷으로 복구).
- **허용 출처**: `partflow.world.allowed-origins`(기본 `http://localhost:5173`)로 `/ws`와 `GET /api/world/**`, `GET /api/recalls`만.
- **이벤트 순서**: 보장하지 않는다. 정각의 `CLOCK`과 MRP 자동 발주의 `PO_SENT` 순서를 맞추지 않는다.
- **`X-Sim-Time` 헤더로 시계가 전진할 때**: `CLOCK`을 방송하지 않는다(FR-CLK-04대로 정각 호출만).
- **`PO_SENT`의 코드**: 발주 이벤트에 협력사·품목 코드를 담는다(커밋 후에 다시 조회하지 않는다).

## 추가 결정 11 (M7 계획)

- **완주 테스트의 위치와 DB**: 시뮬레이터 모듈의 테스트에서만 부품다있소를 같은 JVM에 띄운다(의존은 `testImplementation`에만, main 코드에서는 참조 금지). 로컬 시드가 필요하므로 이 테스트 전용 MySQL 컨테이너를 쓴다. 두 앱의 설정이 섞이지 않게 시뮬레이터 설정 파일은 `simulator.yml`.
- **완료 기준**: 7일 완주(시드 고정, `errorCount` 0, 라인 정지 횟수는 기록만), 정지·복구(공급 중단 수동 주입), 품질 시나리오(MAX 14일) 세 테스트.
- **시작 동작**: `sim.reset-on-start`(기본 true)면 켜질 때 초기화. 시작 배속은 0. 로컬 DB의 업무 데이터가 지워진다(local 프로필만).
- **딜러의 첫 주문**: 초기화 직후 한 번, 수량 규칙은 일일 주문과 같고 `dueAt`은 다음 날 22:00.
- **멈춘 뒤 재개**: 실패한 작업을 큐에 두고 배속을 올리면 그 작업부터.
- **에러 범위**: 예상한 409는 에러가 아니다. 그 밖의 4xx는 세고 계속, 재시도 후에도 남은 5xx는 세고 멈춘다.
- **`/sim/state`의 라인 상태**: 부품다있소 `GET /api/line-status`를 그대로 전달.
- **재시도 간격**: `sim.retry.*` 설정, 기본값은 명세 그대로.
- **알려진 한계**: 생산계획 등록과 차 생산은 멱등키가 없어 응답을 못 받은 뒤 재시도하면 중복될 수 있다. 지금은 고치지 않는다.
- **48대분**: 품목마다 대당 소요량 × 48. 직물·가죽도 각각 48대분.
- **`sim.stop-at`**: 지정한 가상 시각까지 돌고 멈춘다(테스트와 M9 헤드리스 실행용).

### M7을 구현하며 정한 것

- **한 작업은 변경 호출 하나**: 부품다있소가 응답하지 않아 멈추면 그 작업을 통째로 다시 실행한다. 그래서 딜러의 주문은 사양마다, 물류 지연은 납품마다 작업을 따로 잡고, 납품 번호는 출하를 예약할 때 정한다(다시 실행해도 같은 번호). 불합격 수량도 납품마다 한 번만 정한다.
- **난수 파생**: 시드 = SHA-256("마스터 시드|에이전트 이름")의 앞 8바이트. 이름은 `dealer`, `supplier:SUP-01`…, `logistics`, `service-shop`, `events`, `events:manual`.
- **라인 정지·재개 횟수**: 시뮬레이터가 응답으로 센다(재고 부족이 처음 나오면 정지, 그 뒤 처음 성공하면 재개). 완주 테스트에서 부품다있소가 낸 `LINE_STOPPED`·`LINE_RESUMED` 수와 같은지 확인한다.
- **정비소**: 고장 여부와 시점은 차가 나올 때 미리 정한다(난수를 쓰는 순서가 생산 순서로 고정된다). 숨은 불량이 아닌 고장은 그 차에 들어간 품목 중 하나를 골라 LOT 번호 없이 클레임한다.
- **공급 중단의 연장**: 중단 중인 협력사에 다시 중단이 걸리면 끝나는 시각을 그때부터 다시 센다. `RESUME`은 연장된 시각에 한 번만 보낸다.
- **MAX 속도**: 부품다있소 시계에는 배속 20으로 알린다(화면용 숫자가 없다). `PUT /sim/speed`로는 줄 수 없고 설정으로만 준다.
- **`sim.loop-enabled`**: false면 스텝을 자동으로 돌리지 않는다. 정지·복구와 품질 시나리오 테스트가 스텝을 직접 실행해, 사건을 주입한 가상 시각이 실행마다 같게 한다.
- **compose**: 부품다있소에 healthcheck(8080 포트)를 두고 시뮬레이터는 그 뒤에 뜬다. 그래야 켜질 때의 초기화가 성공한다.
- **지난 시각의 작업**: 지금 실행 중인 작업보다 이른 시각으로 예약하면 그 시각으로 당긴다(`X-Sim-Time`이 뒤로 가지 않게).

## 추가 결정 12 (M8 계획)

- **의심 표시의 복원**: 스냅샷에 `suspects`를 추가한다. `GET /api/quality/suspects`와 같은 조회 로직을 재사용한다.
- **주차칸과 차 색**: 순번은 서버가 내려준다. `CAR_PRODUCED`와 스냅샷 `recentVehicles`에 `seq`(전체 생산 순번)를 넣고, 3D는 칸 = `seq % 21`, 색 = `seq % 6`으로만 계산한다. `seq`는 `vehicle.seq` 컬럼(V6)에 저장하며 VIN의 순번과 같은 값이다.
- **"불량 통보" 버튼의 LOT**: 패널에 보이는 가장 최근 LOT을 `lotNo`로 명시해 보낸다.
- **가상 시각 보간**: 마지막 `CLOCK` + 1시간에서 멈춘다. 배속 0이면 멈춘다.
- **글꼴**: Noto Sans KR을 `@fontsource`로 함께 빌드한다.
- **접속 주소**: 코드의 기본값에 `VITE_*` 빌드 인자로 덮어쓴다. 설정 파일은 커밋하지 않는다.
- **복원되지 않는 것**: 이벤트 로그, 6초 깜박임, 하역·복귀 중인 트럭. 6.6에 적었다.
- **프로토타입**: 장면 구성은 그대로 옮기고, 가짜 백엔드 코드(재고 계산, 주문, 불량 판정)는 전부 지운다.

## 추가 결정 13 (M9 계획)

- **이익 기여**: Σ공헌이익 − (고정비 손실 + 재고 유지비 + 긴급 비용 + 리콜 비용). "못 만든 대수 × 공헌이익"은 Σ공헌이익에 이미 반영돼 있어 다시 빼지 않고 참고 수치로만 낸다.
- **못 만든 대수**: 정지 시간 × 시간당 생산 능력(60 ÷ 택트).
- **compare 실행 방식**: 완주 테스트처럼 부품다있소와 테스트용 MySQL을 같은 JVM에 띄운다. CI에서는 돌리지 않고 로컬에서 실행한다. 전체 실행 시간도 결과에 남긴다.
- **동봉 리포트**: 기본 시드(42)의 30일 BASELINE 리포트를 시뮬레이터 리소스에 넣는다. 시드, 생성 날짜, 커밋 번호를 기록하고 3D 실적 보드에 "기준 리포트 생성일"을 표시한다. M9의 마지막 단계에서 다시 만든다.
- **발주 배수**: `sim.baseline.order-factor`(기본 1.1). compare는 1.1과 1.3을 모두 돌려 표에 함께 넣는다. README에는 기준 방식의 가정(주 1회 발주, 배수, LOT 기록 없음)을 표 바로 위에 적는다.
- **JSON 로그·`traceId`**: M9의 관측 묶음에 넣는다.
- **커버리지**: JaCoCo로 재서 README에 적는다. 빌드 실패 조건으로는 걸지 않는다.
- **성능 측정과 시연 영상**: 측정은 개발 PC에서 하고 사양을 적는다. 영상은 README에 링크 자리만 둔다.
- **불리한 결과**: 부품다있소가 불리하게 나온 지표도 빼거나 고치지 않고, 원인 분석을 붙여 그대로 적는다.

### M9를 구현하며 정한 것

- **긴급 발주 수량(BASELINE)**: 직전 정기 발주의 주간 사용량 ÷ 7 × 다음 정기 발주까지 남은 일수(최소 1일). 사람이 "다음 발주 때까지 버틸 만큼"만 급히 시키는 것을 흉내 낸다. 같은 품목의 긴급 발주가 오는 중이면 또 내지 않는다.
- **정기 발주의 `needBy`**: 발주 시각 + 72시간. 리드타임보다 길어 `late`가 되지 않는다.
- **BASELINE의 안전장치**: 시계 응답에 MRP 결과가 오면(부품다있소가 MRP를 켠 채 떠 있으면) 멈춘다.
- **리콜 대상 세기**: PARTFLOW는 `GET /api/recalls`의 수, BASELINE은 기간 추적 결과의 합집합. 두 값 모두 시뮬레이터가 센다.
- **실적의 스냅샷 복원**: 부품다있소는 마지막 `KPI` 값을 메모리에만 두고 스냅샷의 `kpi`로 준다.
- **실적 보드의 위치와 로그**: 보드는 오른쪽 패널의 맨 위 카드로 둔다. `KPI` 이벤트는 `CLOCK`처럼 가상 1시간마다 와서 이벤트 로그(최근 20개)를 덮어 버리므로 로그에 넣지 않는다.
- **compare 실행 방법**: `./gradlew compare -Pseeds=42-51 -Pdays=30`. 조건마다 부품다있소를 새로 띄우지 않고, MRP를 끈 것 하나(BASELINE 1.1·1.3)와 켠 것 하나(PARTFLOW)를 차례로 띄워 시드마다 초기화해서 쓴다.
- **Grafana 접근**: 로그인 화면을 끄고 익명 보기 전용으로 둔다. 비밀번호를 두지 않아도 되고 기본 관리자 계정으로도 들어갈 수 없다. 포트는 127.0.0.1에만 연다.
- **JSON 로그의 기본값**: 세 앱 모두 `LOG_FORMAT`의 기본이 `logstash`다. 로컬에서 사람이 읽는 로그가 필요하면 `LOG_FORMAT=`으로 비운다.
- **성능 비교용 설정**: BOM 전개 방식, MRP chunk 크기, 재고 락 전략을 설정으로 바꿀 수 있게 했다. 기본값은 모두 기존 동작(재귀 조회, 500, 비관적 락)이다. 낙관적 락에서 충돌한 요청은 503 `LOCK_CONFLICT`로 응답한다.
- **성능 측정 환경**: compose와 별도로 측정 전용 MySQL 컨테이너와 부품다있소 jar를 띄운다(`perf/run.sh`). 측정 데이터가 로컬 개발 DB에 섞이지 않는다.
- **차 생산의 묶음 처리(8.2)**: 동시 50에서 p95가 540ms로 목표(300ms)에 못 미쳐, 재고 잠금을 쥔 구간의 DB 왕복을 줄였다. 재고 행 잠금과 LOT 조회는 품목 묶음으로 한 번씩, `inventory_tx`(ISSUE)와 `lot_consumption`은 MyBatis 다중 행 INSERT로, LOT·재고 차감은 Hibernate JDBC 배치(`hibernate.jdbc.batch_size=50`, `rewriteBatchedStatements`)로 보낸다. 번호 발급(`number_sequence`)은 `LAST_INSERT_ID(값)`으로 새 번호를 응답에 실어 받는다. 잠금 순서(inventory → production_plan → lot), 선입선출, 이력 내용은 그대로다. `lot_consumption` 엔티티는 쓰는 곳이 없어 지웠다(테이블은 그대로). 결과는 p95 348ms로 여전히 미달이며, 목표는 바꾸지 않고 README에 그대로 적었다.
- **perf/run.sh는 매번 jar를 다시 만든다**: 예전 jar가 남아 있으면 바뀐 코드가 측정에 반영되지 않는다(실제로 한 번 예전 jar로 재서 수치가 그대로였다).
- **제품 트리의 모양(datagen)**: 완성품 하나 아래로 깊이 6까지 가지가 2개씩(품목 127개). 품목 5만이면 트리 393개다. 정전개 한 번이 126개 노드를 돌려준다.
