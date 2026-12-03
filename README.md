# 부품다있소 (partflow)

가상 자동차 회사 다운자동차의 부품 흐름(BOM → MRP → 발주·입고 → 생산 → LOT 추적 → ERP 연계)을 관리하는 백엔드 시스템.

- 요구사항: [docs/requirements.md](docs/requirements.md)
- 결정 기록: [docs/decisions-01.md](docs/decisions-01.md)

## 실행

```bash
cp .env.example .env   # 비밀번호를 바꾼다 (local 프로필로 뜬다)
docker compose up --build
curl http://localhost:8080/actuator/health   # 부품다있소 API
curl http://localhost:8082/actuator/health   # 가상 ERP
curl http://localhost:8081/sim/state         # 시뮬레이터
```

3D 월드는 브라우저에서 <http://localhost:5173>으로 연다.

### 시뮬레이터

시뮬레이터(8081)는 딜러, 협력사, 물류, 생산 라인, 정비소, 품질 담당자를 흉내 내며 부품다있소 API를 부른다. 부품다있소 DB에는 접근하지 않는다.

- 켜질 때 부품다있소를 시드 상태로 초기화하고(**업무 데이터가 지워진다**, `sim.reset-on-start`) 정지 상태(배속 0)로 기다린다.
- 가상 시각은 2026-12-01 06:00에서 시작하고 한 스텝이 가상 1시간이다. 배속 1이면 실제 1초에 한 스텝이다.

```bash
curl -X PUT localhost:8081/sim/speed -H 'Content-Type: application/json' -d '{"speed": 5}'   # 0(정지)·1·5·20
curl localhost:8081/sim/state                                                                 # 가상 시각, 생산 대수, 라인 정지 횟수, errorCount
curl -X POST localhost:8081/sim/events -H 'Content-Type: application/json' -d '{"type": "SUPPLIER_HALT", "supplierCode": "SUP-04"}'
curl -X POST localhost:8081/sim/reset                                                         # 처음부터 다시
```

수동 사건은 `SUPPLIER_HALT`, `LOGISTICS_DELAY`, `HIDDEN_DEFECT`, `SUPPLIER_RECALL_NOTICE`다. 설정(`sim.*`)의 기본값은 `apps/simulator/src/main/resources/simulator.yml`에 있고, 실행 인자나 환경 변수로 바꾼다(예: `--sim.random-seed=7`, `--sim.speed=MAX --sim.stop-at=2026-12-15T06:00:00`).

### 3D 월드

3D 월드(5173)는 부품다있소가 보내는 스냅샷(`GET /api/world/snapshot`)과 이벤트(`/ws` → `/topic/world`)만 보고 그린다. 재고·발주·불량은 계산하지 않고, 배속과 수동 사건은 시뮬레이터에 부탁한다.

- 처음에는 배속이 0이라 멈춰 있다. 상단 바의 배속 버튼(×1·×5·×20)을 누르면 움직인다.
- 건물을 누르면 오른쪽 패널에 공장·협력사·출고장 정보가 나온다. 협력사 패널에서 “불량 통보”, “24시간 공급 중단”을 보낼 수 있다.
- 새로고침하거나 연결이 끊겼다 다시 붙으면 스냅샷으로 현재 상태를 다시 받는다. 이벤트 로그, 불량 깜박임, 하역·복귀 중이던 트럭은 복원하지 않는다.
- 주소는 `http://localhost:5173`이어야 한다(부품다있소와 시뮬레이터가 이 출처만 허용한다).

```bash
cd frontend/world-3d
npm ci
npm run dev      # 개발 서버(5173). compose의 world-3d와 같은 포트라 둘 중 하나만 띄운다
npm run check && npm test && npm run build
```

접속 주소를 바꾸려면 빌드할 때 `VITE_PARTFLOW_URL`, `VITE_SIM_URL`을 준다(기본값 `http://localhost:8080`, `http://localhost:8081`).

### IDE에서 직접 실행할 때

`application-local.yml`과 `application-prod.yml`은 커밋하지 않는다. IDE나 `./gradlew bootRun`으로 실행하려면 `apps/partflow-api/src/main/resources/application-local.yml`을 만들고 `--spring.profiles.active=local`로 띄운다.

```yaml
spring:
  datasource:
    url: jdbc:mysql://localhost:3306/partflow   # .env의 MYSQL_PORT
    username: partflow
    password: (.env의 PARTFLOW_DB_PASSWORD)
```

`docker compose`로 띄울 때는 이 파일 없이 `.env` 값만 쓴다.

## 빌드·테스트

```bash
./gradlew build        # Docker 필요(Testcontainers)
```

완주 테스트(`apps/simulator`의 `e2e` 패키지)는 실제 부품다있소와 MySQL에 시뮬레이터를 붙여 가상 7일·14일을 돌린다. 결과는 `apps/simulator/build/reports/sim/`에 남는다.

## 알려진 한계

- **ERP 전송 순서**: 같은 발주의 구매오더와 취소 전표가 재시도 때문에 순서가 바뀌어 ERP에 도착할 수 있다. 가상 ERP는 전표를 따로 저장만 하므로 문제가 없지만, 실제 ERP라면 같은 발주의 전표는 순서를 보장해야 한다.
- **Relay는 단일 인스턴스 전제**: 행을 `SKIP LOCKED`로 집으므로 여러 인스턴스가 같은 행을 동시에 보내지는 않지만, 잠금 시간(30초)이 지나면 다시 집힐 수 있다. 이 경우의 중복 전송은 멱등키로 막는다.
- **실시간 방송은 저장하지 않는다**: 이벤트는 커밋 직후 메모리 브로커로 한 번 보내고 끝이다. 방송에 실패하거나 3D 월드가 끊겨 있던 동안의 이벤트는 다시 보내지 않고, 3D가 재연결할 때 스냅샷(`GET /api/world/snapshot`)으로 현재 상태를 다시 받는다. 서버를 여러 대 띄우면 외부 브로커가 필요하다.
- **시뮬레이터 재시도와 중복**: 생산계획 등록과 차 생산에는 멱등키가 없다. 부품다있소가 처리했는데 응답만 받지 못한 경우 시뮬레이터가 재시도하면 계획이나 차가 한 번 더 만들어질 수 있다. 납품·입고는 납품 번호가 멱등키라 안전하다.
- **의심 LOT 이벤트**: 같은 LOT의 클레임이 동시에 들어오면 `QUALITY_SUSPECT` 방송이 빠질 수 있다. 의심 LOT 조회(`GET /api/quality/suspects`)에는 나온다.

## 진행 상황

- [x] M0 저장소·인프라
- [x] M1 마스터·BOM
- [x] M2 시계·MRP
- [x] M3 발주·납품·입고
- [x] M4 생산·추적·품질
- [x] M5 ERP 연계
- [x] M6 이벤트·3D용 API
- [x] M7 시뮬레이터
- [x] M8 3D 월드
- [ ] M9 효과 측정·성능·문서
