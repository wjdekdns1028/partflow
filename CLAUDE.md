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
- 실행: docker compose up (루트 compose.yaml, .env 필요, local 프로필)
- IDE 실행: --spring.profiles.active=local (application-local.yml 필요)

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
