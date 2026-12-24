# ADR-002: 도메인 이벤트의 Kafka 전달에 Outbox + outbox-poller 사용

- 상태: 채택됨 (기존 구현을 문서화)
- 범위: 도메인 상태 변경 뒤 Kafka 이벤트 전달과 DLQ 처리

## 맥락과 결정

도메인 변경과 외부 Kafka 발행을 분리해 전달 실패·재시도·추적을 관리한다. Kafka로 전달되는 도메인 이벤트는 직접 발행하지 않고 **Domain Event → Outbox 저장 → outbox-poller → Kafka** 흐름을 사용한다.

MySQL 생산자는 `OutboxEventListPublishPort` → `SpringOutboxEventListPublishAdapter`(주입된 `ApplicationEventPublisher`) → `OutboxEventListListener` → `JpaOutboxAdapter`가 Outbox를 기록하고, `outbox-poller`가 general/broadcast/DLQ를 폴링해 `KafkaEventPublisher`로 전달한다.

## 근거와 결과

- Outbox 레코드로 발행 실패·재시도·DLQ 상태를 추적한다.
- producer 비즈니스 로직은 브로커 전송 세부를 직접 갖지 않는다.
- `common-outbox`의 상태 전이 메서드로 실패 처리를 일관되게 한다.
- topic/header/payload/`__TypeId__` 변경은 producer·consumer·DLQ·설정의 계약 변경이다.
- 상태 필드를 직접 수정하거나 실패를 로그만 남기고 삼키지 않는다. 의미적 적합성은 `arch-reviewer`, 관련 테스트, 계약 영향 조사를 함께 사용한다.

## 폴러는 한 대만 돌린다

릴레이는 MySQL·MongoDB 모두 행에 선점(lease)을 표시하지 않는다. MongoDB에만 있던 5분 선점은 제거했다.

- **근거**: 배포가 이전 컨테이너를 지운 뒤 새로 띄우는 safe recreate라 폴러가 겹치지 않는다. 선점이 있으면 강제 종료 때 전송 중이던 행과 같은 키의 뒤 행이 최대 5분 막힌다.
- **대가**: 이 전제를 코드가 지켜 주지 않는다. 두 대가 뜨면 같은 행을 둘 다 보내 중복이 늘고, 같은 키의 순서도 보장하지 못한다.
- **다시 볼 때**: 폴러를 여러 대로 늘리거나 blue/green으로 배포하려면 두 저장소에 선점을 먼저 넣는다.

## 관련 근거

- `docs/ARCHITECTURE.md` §8.4–8.5
- `docs/modules/COMMON.md`의 Outbox/DLQ 절
- `.claude/rules/architecture.md`, `.claude/rules/external-contracts.md`

## MongoDB 업무 저장소

MongoDB 생산자도 JPA 와 같이 발행 포트 → Spring 이벤트 → `OutboxEventListListener` → `OutboxSaveService` → `MongoOutboxAdapter` 로 기록하며, 같은 데이터베이스의 업무 트랜잭션에 참여한다. 별도 MySQL 쓰기가 성공해도 MongoDB 커밋은 실패할 수 있기 때문이다.
Kafka 전송과 ACK 후 상태 기록 사이에는 중복 가능성이 남는다. 소비자는 원본 ID를 기준으로 중복을 처리한다. [저장소별 운영 절차](../modules/OUTBOX_POLLER.md#mongodb-릴레이)를 따른다.

chat의 메시지 요청에서 원자적으로 저장하는 대상은 영속 요청·메시지 방송·배지 방송과 각 순번이다. 실시간 ACK 경로에서 본문 삽입과 방별 집계를 기다리지 않도록 이들은 기존처럼 `ChatMessagePersistEvent`를 받아 나중에 저장한다. 따라서 방송이 본문 저장보다 앞설 수 있다. 방 생성·수정·참여·퇴장·삭제는 기존대로 직접 반영한다.
