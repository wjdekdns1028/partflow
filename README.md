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
```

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

## 알려진 한계

- **ERP 전송 순서**: 같은 발주의 구매오더와 취소 전표가 재시도 때문에 순서가 바뀌어 ERP에 도착할 수 있다. 가상 ERP는 전표를 따로 저장만 하므로 문제가 없지만, 실제 ERP라면 같은 발주의 전표는 순서를 보장해야 한다.
- **Relay는 단일 인스턴스 전제**: 행을 `SKIP LOCKED`로 집으므로 여러 인스턴스가 같은 행을 동시에 보내지는 않지만, 잠금 시간(30초)이 지나면 다시 집힐 수 있다. 이 경우의 중복 전송은 멱등키로 막는다.
- **실시간 방송은 저장하지 않는다**: 이벤트는 커밋 직후 메모리 브로커로 한 번 보내고 끝이다. 방송에 실패하거나 3D 월드가 끊겨 있던 동안의 이벤트는 다시 보내지 않고, 3D가 재연결할 때 스냅샷(`GET /api/world/snapshot`)으로 현재 상태를 다시 받는다. 서버를 여러 대 띄우면 외부 브로커가 필요하다.
- **의심 LOT 이벤트**: 같은 LOT의 클레임이 동시에 들어오면 `QUALITY_SUSPECT` 방송이 빠질 수 있다. 의심 LOT 조회(`GET /api/quality/suspects`)에는 나온다.

## 진행 상황

- [x] M0 저장소·인프라
- [x] M1 마스터·BOM
- [x] M2 시계·MRP
- [x] M3 발주·납품·입고
- [x] M4 생산·추적·품질
- [x] M5 ERP 연계
- [x] M6 이벤트·3D용 API
- [ ] M7 시뮬레이터
