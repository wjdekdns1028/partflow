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

## 진행 상황

- [x] M0 저장소·인프라
- [x] M1 마스터·BOM
- [x] M2 시계·MRP
- [x] M3 발주·납품·입고
- [x] M4 생산·추적·품질
- [ ] M5 ERP 연계
