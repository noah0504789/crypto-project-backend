# outbox-poller — 모듈 작업 지침

이 파일은 `outbox-poller/` 안에서 코드를 작업할 때만 적용된다. 공통 규칙은 루트 `../CLAUDE.md`와 `../.claude/rules/*.md`를 따르며 여기서는 반복하지 않는다. 상세 구조·동작·근거는 [`../docs/modules/OUTBOX_POLLER.md`](../docs/modules/OUTBOX_POLLER.md)를, Outbox 패턴 전반은 [`../docs/modules/COMMON.md §5.1`](../docs/modules/COMMON.md)을 참고한다.

이 모듈은 **전 서비스의 이벤트 발행 경로**다. Kafka/Outbox/DLQ·스키마 변경은 `../.claude/rules/git-safety.md`의 Plan Mode 우선 대상이며, 파급이 크므로 수정 전 영향 분석·계획을 먼저 제시한다.

## 모듈 역할과 적용 범위

Transactional Outbox 패턴의 **공용 릴레이**(단일 모듈, `crypto-bootstrap` + `crypto-kotlin`, 본 코드는 코틀린). MySQL `event` DB의 `outbox`/`dlq`를 폴링해 Kafka로 발행한다.

- `EventPublisherPort` 빈(`KafkaEventPublisher`)을 가진 **유일한** 서비스다. 릴레이는 폴러의 `OutboxRelayService`(`@Service`, `OutboxRelayUseCase`) 하나이고, `OutboxRelayConfig`는 저장소 목록(`OutboxRelayStores`: MySQL `JpaOutboxRelayAdapter`·`JpaDlqRelayAdapter`, DB 마다 `MongoOutboxRelayAdapter`·`MongoDlqRelayAdapter`)만 만든다. 생산 서비스 쪽 기록은 core 의 `OutboxSaveService`·`DlqSaveService` 가 영속 포트 어댑터(`JpaOutboxAdapter`·`JpaDlqAdapter` / `MongoOutboxAdapter`·`MongoDlqAdapter`)를 불러 맡고, 폴러는 MongoDB 어댑터를 띄우지 않는다.
- 도메인 로직 없음. 상태 전이는 common-outbox 도메인 메서드(`markPublished`/`markFailed`/`increaseRetryCnt`/`markPublishFailed`)로만.

`outbox-poller/`에 코드 변경이 없는 작업엔 이 파일을 적용하지 않는다.

## 주요 변경 규칙

- **발행 헤더·목적지 계약 보존**: `KafkaEventFactory`가 생성하는 헤더(`KafkaHeaders.KEY`, `event_id`, `transaction_id`, `dlq_id`, `__TypeId__`)와 `KafkaEventPublisher`가 선택하는 목적지(`Outbox.getDestination()`=`aggregateType`=토픽)는 모든 소비자가 의존하는 계약이다. `event_id`는 Outbox/DLQ 레코드 ID를 사용해 재발행에도 동일하게 유지한다. 임의 변경 금지(→ `../.claude/rules/external-contracts.md`).
- **폴링 정책은 Config**: 주기/배치/재시도는 `../git-config-repo/dynamic/outbox-poller.yml`의 `poller.*`. `BROADCAST`(300ms)와 `GENERAL`(5000ms) 분리, DLQ(10000ms)와 FAILED 복구(10000ms)를 각각 설정한다. 스케줄러 풀은 네 작업이 서로 기다리지 않도록 4개 스레드를 사용하고, 저장소는 한 작업 안에서 차례로 돈다. 스케줄 상수를 코드에 하드코딩하지 않는다.
- **상태 전이는 도메인 메서드로**: 폴링 성공/실패 처리는 `OutboxRelayService.publishPending`/`publishDlq`가 포트를 통해 저장소 어댑터에 맡긴다(MySQL 은 도메인 메서드 후 저장). 여기서 직접 SQL로 상태를 바꾸지 않는다. Outbox 행은 Kafka ACK 이후 `PUBLISHED`로 전이한다. 실패하면 재시도 간격을 적용하고, 재시도를 소진하면 `FAILED`로 저장한 뒤 ERROR를 남긴다. 둘 다 같은 키의 뒤 행을 막지 않는다. 발행 흐름은 `publishPending`의 Reactor 파이프라인이며, 저장소는 `dispatchType`별 전용 스레드에서만 만지고 한 차례는 모든 ACK를 처리한 뒤 끝난다(Kafka 콜백 스레드에서 DB를 만지지 않는다).
- **at-least-once 전제 유지**: Kafka 트랜잭션이 비활성(주석)이라 Kafka ACK 후 `markPublished` 반영 전 크래시 시 중복 발행이 가능하다. 소비자 멱등성 전제를 깨는 변경(트랜잭션 on/off, 발행 순서)은 전 소비자 영향을 함께 본다.
- **폴러는 한 대만**: 행에 선점을 표시하지 않으므로 인스턴스를 늘리거나 겹쳐 띄우는 배포로 바꾸지 않는다(→ `../docs/decisions/ADR-002-outbox-for-kafka-delivery.md`).
- **DLQ 제어 상태**: `DlqPollerState`(AtomicBoolean)는 `DlqEventScheduler`의 게이트다. `DlqPollerController`(`PUT /dlq-poller/start|stop`)로 토글하고, `DlqPollerState` 생성자가 `poller.dlq.enabled`(운영 기본 `false`)로 초기화한다. 이 제어 엔드포인트는 인증이 확인되지 않으니(§확인 필요) 노출/통제 변경은 게이트웨이·네트워크 격리와 함께 본다(→ `../.claude/rules/security.md`).
- **FAILED Outbox 복구**: `PUT /failed-outbox-poller/start|stop`으로 토글한다. `FailedOutboxPollerState` 생성자가 `poller.outbox-failed.enabled`(기본 `false`)로 초기화한다. 복구 폴러는 `OutboxRelayService.requeueFailed`로 오래된 행부터 `PENDING`으로 돌려놓고 재시도 횟수를 초기화한다. Kafka 발행과 ACK 판정은 GENERAL·BROADCAST 폴러를 경유한다.
- **event 스키마는 공유 계약**: `outbox-poller/src/main/resources/sql/schema.sql`의 `outbox`/`dlq` 테이블·인덱스는 **모든 서비스가 기록하는 대상**이다. 컬럼/인덱스 변경은 common-outbox 엔티티(`Outbox`/`Dlq`)·생산 서비스 전체와 함께 본다.

## 주요 파일 안내

| 파일 | 역할 |
|---|---|
| [`.../outbox/OutboxEventScheduler.kt`](src/main/kotlin/org/example/outboxpoller/outbox/OutboxEventScheduler.kt) | GENERAL/BROADCAST 폴링(`publishPending`) |
| [`.../dlq/DlqEventScheduler.kt`](src/main/kotlin/org/example/outboxpoller/dlq/DlqEventScheduler.kt) | DLQ 폴링(상태 게이트) |
| [`../common/common-event/.../KafkaEventFactory.java`](../common/common-event/src/main/java/org/example/common/event/KafkaEventFactory.java) | payload와 Kafka 공통 헤더로 `Message` 생성 |
| [`.../infra/event/KafkaEventPublisher.kt`](src/main/kotlin/org/example/outboxpoller/infra/event/KafkaEventPublisher.kt) | `EventPublisherPort` 구현(목적지·StreamBridge 전송·Outbox ACK future) |
| [`.../dlq/DlqPollerController.kt`](src/main/kotlin/org/example/outboxpoller/dlq/DlqPollerController.kt) · [`DlqPollerState.kt`](src/main/kotlin/org/example/outboxpoller/dlq/DlqPollerState.kt) | DLQ 런타임 start/stop |
| [`.../infra/datasource/DataSourceConfig.kt`](src/main/kotlin/org/example/outboxpoller/infra/datasource/DataSourceConfig.kt) | event DB 데이터소스 + `transactionManager` |
| `src/main/resources/sql/schema.sql` | `outbox`/`dlq` 스키마(공유) |
| `../git-config-repo/dynamic/outbox-poller.yml` | 폴링 주기/배치/재시도·트랜잭션·DB |

## 검증 명령

- 컴파일: `./gradlew :outbox-poller:compileKotlin`
- 테스트: `./gradlew :outbox-poller:test`
- 서비스 CI: `./gradlew outboxPollerCi`

전체 build, 전체 test, `bootRun`, 실행, 배포는 명시적 요청 없이 수행하지 않는다.

## 확인 필요 항목

확정된 결함으로 단정하지 않는다. 코드 변경 전 사용자 확인이 필요하다. 상세·근거는 [`../docs/modules/OUTBOX_POLLER.md §7`](../docs/modules/OUTBOX_POLLER.md)와 [`../TODO.md`](../TODO.md).

- DLQ와 FAILED Outbox 제어 API의 모듈 계층 인증 미확인(→ TODO 1.12)
