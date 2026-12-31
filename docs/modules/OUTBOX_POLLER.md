# OUTBOX_POLLER — outbox-poller 서비스 상세 기준 문서

> - **문서 상태**: 검증 완료
> - **기준 브랜치**: `main`
> - **기준 일자**: 2026-07-25
> - **검증 기준**: 실제 애플리케이션 코드 및 Config Repository(`git-config-repo/`)
> - **재검증 조건**: 아래 중 하나라도 변경되면 이 문서를 다시 검증한다.
>   - 폴링 스케줄·정책(`outbox-poller.yml`의 `poller.*`, `OutboxEventScheduler`, `DlqEventScheduler`) 변경
>   - 발행 로직(`KafkaEventPublisher`) 또는 릴레이 `OutboxRelayService`·릴레이 어댑터(`JpaOutboxRelayAdapter`·`MongoOutboxRelayAdapter` 등) 변경
>   - event DB 스키마(`outbox-poller/.../sql/schema.sql`의 `outbox`/`dlq`) 변경
>   - DLQ 제어 API(`DlqPollerController`, `DlqPollerState`) 변경

## 1. 문서 목적과 기준 시점

이 문서는 `outbox-poller` 서비스의 구조·동작·근거를 사람과 AI가 필요할 때 찾아 읽기 위한 상세 문서다. 문서와 코드가 어긋나면 코드가 기준이다(루트 `docs/ARCHITECTURE.md` 원칙과 동일). 짧은 작업 규칙은 [`../../outbox-poller/CLAUDE.md`](../../outbox-poller/CLAUDE.md)에 있으며 여기서는 반복하지 않는다. Outbox 패턴의 **발행(write) 측**과 이벤트/엔티티 구성은 [`COMMON.md §5.1`](COMMON.md)에 있고, 이 문서는 **릴레이(poller) 측**을 다룬다.

## 2. 모듈 역할

Transactional Outbox 패턴의 **공용 릴레이**. 모든 서비스가 자기 트랜잭션에서 MySQL `event` DB의 `outbox`/`dlq` 테이블에 기록한 이벤트를, outbox-poller가 주기적으로 폴링해 Kafka로 발행한다. 서비스는 Kafka로 직접 쏘지 않고 이 릴레이에 위임한다.

- **`EventPublisherPort` 빈(`KafkaEventPublisher`)을 가진 유일한 서비스.** 릴레이 `OutboxRelayService`(`@Service`)는 폴러에만 있고, `OutboxRelayConfig`가 만든 저장소 목록(`OutboxRelayStores`: MySQL + `mongo.databases`의 각 DB)과 이 포트를 받는다. MongoDB 릴레이 어댑터는 DB 마다 하나씩 필요해 설정에서 만든다.
- 저장소: MySQL `event` DB(`mysql.event.*`). 도메인 로직 없음 — 상태 전이(`markPublished`/`markFailed` 등)는 common-outbox 도메인 메서드로만.

## 3. 실행 구조와 주요 의존성

| 구분 | 내용 |
|---|---|
| Gradle·실행 | `:outbox-poller` 단일 모듈(`crypto-bootstrap` + `crypto-kotlin`). 본 코드는 코틀린, 기존 테스트는 Java, Docker 이미지 `crypto-outbox-poller` |
| 진입점·네트워크 | `org.example.outboxpoller.Main`(실행 클래스는 `MainKt`), `@EnableScheduling`, 포트 `9200` |
| 공통·저장소 | `common-core`, `common-outbox`, `spring-boot-starter-web`, `data-jpa`, `ulid-creator`; `schema.sql`로 `outbox`/`dlq` 생성 |
| Kafka | `stream-kafka`, `default-binder: kafka`, 트랜잭션 비활성, at-least-once 릴레이 |
| 원격 설정 | `outbox-poller,mysql,kafka,monitoring`; 브로커 공통 설정은 `infrastructure/kafka.yml` |

의존성 전체 그래프는 [`docs/dependencies.md`](../dependencies.md)에서 확인할 수 있다.

## 4. 폴링 동작

`@EnableScheduling` + `@Scheduled(fixedDelayString=...)`. 정책은 `outbox-poller.yml`의 `poller.*`. 스케줄러 풀은 4개 스레드로 GENERAL, BROADCAST, DLQ, FAILED 복구 작업을 따로 실행한다. 각 작업은 `OutboxRelayService`를 한 번 부르고, 서비스가 저장소(MySQL → 각 MongoDB)를 차례로 돈다. 저장소마다 오류를 따로 잡아 한쪽 장애가 다른 쪽 발행을 막지 않지만, 한쪽이 느리면 다른 쪽은 그만큼 기다린다.

`OutboxPollerProperties`는 `@Validated`로 바인딩하며 `general`/`broadcast` 중첩 객체는 null 을 허용하지 않는 타입 + `@field:Valid`, 각 숫자 정책은 `@field:Positive`로 검증한다(`@field:` 가 없으면 생성자 인자에만 붙어 검증되지 않는다 — `PollerPropertiesBindingUnitTest`). 코드 기본값은 두지 않으므로 dispatch 설정 전체·일부가 누락되거나 0/음수이면 ApplicationContext 생성이 실패해 폴러가 잘못된 값으로 기동하지 않는다.

| 스케줄러 · 메서드 | 대상 | fixed-delay | batch | max-retry | 재시도 간격 | 게이트 |
|---|---|---|---|---|---|---|
| `OutboxEventScheduler.pollGeneral` | Outbox `GENERAL` | 5000ms | 1000 | 21 | 30s | `poller.outbox.general.enabled` |
| `OutboxEventScheduler.pollBroadcast` | Outbox `BROADCAST` | 300ms | 1000 | 21 | 30s | `poller.outbox.broadcast.enabled` |
| `DlqEventScheduler.poll` | DLQ | 10000ms | 100 | — | — | `DlqPollerState.isEnabled()` |
| `FailedOutboxRequeueScheduler.poll` | Outbox `FAILED` | 10000ms | 100 | — | — | `FailedOutboxPollerState.isEnabled()` |

- **dispatchType 분리**: 실시간성이 중요한 `BROADCAST`(chat/notification push 등)는 300ms로 빠르게, 일반 `GENERAL`은 5s로 폴링한다. `OutboxRelayService.publishPending(dispatchType)`가 `createdAt, id` 오름차순으로 PENDING 배치를 조회한다.
- **Outbox 발행 결과**(`OutboxRelayService.publishPending` → `OutboxRelayStorePort`): 브로커 ACK를 받은 행은 `markPublished()`로 전이한다. 실패한 행은 `retryCnt`를 늘리고 한도에 도달하면 `markFailed()`로 전이한다. 재시도를 기다리는 행과 `FAILED`는 건너뛰므로 같은 키의 뒤 행을 막지 않는다. 조회한 순서대로 ACK를 기다리지 않고 보내며, 멱등 프로듀서(`enable.idempotence`, `max.in.flight=5`)라 전송이 실패하지 않는 한 같은 키는 Kafka에도 그 순서로 쌓인다. 재시도하거나 복구한 행은 뒤 행보다 늦게 도착한다. 실패마다 WARN(`[outbox] publish failed`)을 남기고, `FAILED`로 저장한 뒤에만 ERROR(`[outbox] publish gave up`)를 한 번 남긴다. 건너뛴 뒤에는 다른 이벤트가 계속 나가므로, 빠진 이벤트는 이 ERROR나 `outbox_relay_delivery_total{result="failed"}`로 알아챈다. 발행할 행은 차례마다 `findReady`로 한 번에 조회하고, 그 뒤에 들어온 행은 다음 차례에 보낸다. 발행은 건마다 Reactor 파이프라인(전송 → ACK → 완료 표시)이고 한 차례 전송 건수는 batchSize가 상한이다. 저장소 접근은 Kafka 콜백 스레드가 아니라 `dispatchType`별 전용 단일 스레드(`outbox-relay-general`·`outbox-relay-broadcast`, 종료 시 정리)에서만 하고, 스케줄 메서드는 모든 ACK를 처리한 뒤 반환해 다음 `fixedDelay` 차례와 겹치지 않는다. 저장소 오류는 실패 기록으로 삼키지 않고 그 저장소의 차례를 끝낸다. MySQL(`JpaOutboxRelayAdapter`)은 건마다 트랜잭션 하나로 상태를 저장하고(조회 1·갱신 1), 재시도 대기는 마지막 실패 시각(`updatedAt`)으로 판단한다. MongoDB 는 실패 때 기록한 다음 시도 시각(`availableAt`)으로 판단한다. 즉시 실패해도 첫 실패부터 재시도 소진까지 최소 10분이 걸린다.
- **DLQ 발행 결과**(`OutboxRelayService.publishDlq` → `DlqRelayStorePort`): 저장소마다 최대 batchSize 건을 한 번에 조회하고, 오래된 순으로 한 건씩 보내 브로커 ACK 를 기다린 뒤 성공 → `markPublished()`, 실패 → `markPublishFailed()`(재시도 카운트 개념 없음).

## 5. 발행 · 복구 제어

### KafkaEventPublisher (`EventPublisherPort` 구현)
- 메시지 조립은 common-event의 `KafkaEventFactory`에 위임하고, Publisher는 목적지 선택과 `StreamBridge.send`를 담당한다. Outbox 발행은 Kafka 생산자 핸들러가 전달한 전송 future로 결과를 확인한다.
- `publish(Outbox)`: Factory 입력은 payload = `outbox.getPayload()`(JSON), `KEY=partitionKey`, `event_id=outbox.id`, `transaction_id`, `__TypeId__=eventType`. 목적지 = `outbox.getDestination()`(= `aggregateType` = 토픽명). `OutboxRelayService`는 한 차례에 보낸 건들의 ACK를 함께 기다리고, 전송 실패 또는 ACK 실패를 재시도로 처리한다. poller의 Kafka 프로듀서는 `linger.ms=0`으로 설정해 같은 키의 연속 전송에 버퍼 대기를 더하지 않는다.
- `publish(Dlq)`: Factory 입력은 payload = `dlq.getPayload()`, `KEY=aggregateId`, `event_id=dlq.id`, `dlq_id`, `transaction_id`, `__TypeId__=eventType`. 목적지 = `dlq.getDestination()`.
- 헤더 계약(`event_id`, `transaction_id`, `dlq_id`, `__TypeId__`, `KafkaHeaders.KEY`)은 외부 계약 — 소비자(각 서비스의 DLQ consumer 등)와 함께 본다(→ `../../.claude/rules/external-contracts.md`).

### DLQ 런타임 제어 (REST)
- `DlqPollerController`: `PUT /dlq-poller/start`, `PUT /dlq-poller/stop`(경로는 `api-path.dlq-poller.*`). `DlqPollerState`(`AtomicBoolean`)를 토글해 DLQ 폴링을 런타임에 켜고 끈다.
- `DlqPollerState` 자체와 `poller.dlq.enabled`의 초기값은 모두 `false`다. 재기동 후 DLQ 재발행은 자동으로 시작하지 않으며, 운영자가 `PUT /dlq-poller/start`를 호출한 경우에만 실행된다.
- **관찰**: 이 제어 엔드포인트에 모듈 계층 인증이 확인되지 않는다(스타터는 `web`, security 없음). 정지 시 DLQ 재처리가 멈추므로 접근 통제 전제 확인 필요 → §7, TODO.

### FAILED Outbox 복구 제어 (REST)
- `PUT /failed-outbox-poller/start`와 `PUT /failed-outbox-poller/stop`은 `FailedOutboxPollerState`를 토글한다. 기동 초기 상태는 `poller.outbox-failed.enabled`를 따르며 기본값은 `false`다.
- `OutboxRelayService.requeueFailed`는 저장소마다 오래된 `FAILED`부터 선택해 `PENDING`으로 전환하고 `retryCnt`를 0으로 초기화한다. GENERAL·BROADCAST 폴러가 해당 행을 발행하고 브로커 ACK를 확인한다. `FAILED`는 같은 키의 뒤 행을 막지 않으므로, 복구한 행은 이미 나간 뒤 행보다 늦게 도착한다.
- 장애 원인이 해소된 뒤 시작하고 `FAILED` 행을 모두 처리하면 중지한다. 복구할 행이 있으면 커밋 뒤 `[outbox-failed] requeued count=…`를 기록한다. 원인이 남아 있고 복구 폴러가 켜져 있으면 같은 행이 재등록과 실패를 반복할 수 있다.

### 트랜잭션 경계와 보장 수준

poller는 `dispatchType + PENDING` 조건으로 조회하고 각 레코드를 `StreamBridge.send`로 개별 발행한다. 같은 요청에서 파생된 이벤트는 `transaction_id`로 추적한다. Kafka ACK와 DB 커밋 사이에 장애가 나면 재발행할 수 있으므로 소비자는 중복을 처리한다.

| 단계 | 트랜잭션·보장 | 보장하지 않는 것 |
|---|---|---|
| 생산 서비스의 `OutboxEventListListener` → `JpaOutboxAdapter.saveAll` | 같은 EventList의 Outbox 레코드를 event DB에 한 번에 저장 | MongoDB 등 다른 저장소와 event DB 사이의 2PC |
| `OutboxRelayService.publishPending` | 저장소 어댑터가 건마다 `PUBLISHED`/`FAILED`/`retryCnt` 상태를 기록(MySQL 은 Repository 호출 단위 트랜잭션) | 상태 기록과 Kafka send의 원자적 커밋 |
| `KafkaEventPublisher.publish` | Outbox 레코드 하나당 한 번의 Kafka send. 공통 producer의 idempotence·`acks=all` 사용 | 같은 `transaction_id`의 여러 토픽/레코드를 하나의 Kafka 트랜잭션으로 묶는 것 |
| 소비 단계 | consumer별 retry·DLQ·멱등 처리로 최종 수렴 | 서로 다른 consumer와 저장소의 분산 트랜잭션 |

`outbox-poller.yml`의 일반 binder `transaction-id-prefix`는 의도적으로 비활성 상태다. 이를 활성화하는 것만으로 Outbox의 `transaction_id`가 Kafka transaction ID가 되거나 같은 요청의 이벤트가 자동으로 묶이지 않는다. `transaction_id` 단위 원자 발행을 도입하려면 조회·스케줄링을 그룹 단위로 바꾸고, 해당 그룹의 여러 send를 명시적인 Kafka 트랜잭션 경계 안에서 수행해야 한다. 현재 `GENERAL`과 `BROADCAST`는 요구 지연 시간이 달라 별도 스케줄러가 처리하므로 같은 `transaction_id`가 두 경로로 나뉠 수 있다.

현재 선택의 결과는 다음과 같다.

- **장점**: 구조와 운영이 단순하고, 실시간 `BROADCAST`와 일반 이벤트의 polling 주기를 독립적으로 최적화할 수 있다. 일시 실패한 레코드는 다음 polling에서 다시 시도하므로 관련 이벤트 사이에 시간 차이가 생겨도 최종적으로 모두 발행되는 방향으로 수렴한다.
- **부분 발행**: 같은 `transaction_id`의 일부 이벤트가 먼저 `PUBLISHED`되고 나머지가 `PENDING` 또는 `FAILED`일 수 있다. 따라서 “모두 동시에 보이거나 모두 보이지 않음”은 보장하지 않는다.
- **중복 가능성**: Kafka 발행 후 DB 상태 커밋 전에 장애가 발생하면 같은 Outbox가 다시 선택되어 재발행될 수 있다. Kafka producer idempotence는 한 producer session의 전송 재시도 중복을 줄이지만, 이후 polling에서 발생한 애플리케이션 수준 재발행까지 제거하지 않는다.
- **운영 복구**: 재시도를 소진한 행은 `FAILED`로 보존된다. 운영자가 위 복구 API를 켜면 기존 발행 폴러의 대기열로 돌아간다.
- **consumer 전제**: 발행 및 소비 재시도로 중복이 가능하므로 consumer는 이벤트 식별자를 기준으로 멱등하게 처리해야 한다.

`transaction_id`는 현재 Kafka 트랜잭션 ID가 아니라 **한 요청에서 파생된 이벤트들의 correlation ID**다. 요청 단위 조회, 부분 실패 추적, 관련 이벤트 재처리 후보 식별에 사용하며 Kafka 헤더 `transaction_id`로 하류에도 전달한다. 향후 원자 발행이 실제 요구사항이 되면 그룹 조회의 기준으로 재사용할 수 있다.

대안은 다음과 같다.

| 선택지 | 얻는 것 | 비용·한계 |
|---|---|---|
| 현재 poller 유지 | at-least-once, 상태 가시성, dispatchType별 지연 최적화 | 일시적 부분 발행과 중복 허용, FAILED 운영 복구 필요 |
| `transaction_id` 단위 Kafka transaction | 같은 그룹의 Kafka 레코드를 모두 commit/abort | GENERAL/BROADCAST 분리 재설계, DB 상태와 Kafka 사이 중복 구간은 여전히 존재 |
| 단일 Envelope 이벤트 | 요청 단위 발행을 레코드 하나로 단순화 | 이벤트 계약·소비자 결합 증가, 독립 확장·재시도 어려움 |
| Debezium CDC Outbox | MySQL binlog offset 기반 재개, 애플리케이션 poller/발행 상태 로직 축소 | Kafka Connect·connector·binlog 운영 부담, 기본 구성만으로 다중 토픽 원자성은 생기지 않음 |

현재 요구사항은 관련 이벤트가 같은 순간에 노출되는 것보다 **보존된 이벤트를 재시도·운영 복구하여 최종 전달하는 것**을 우선하므로, at-least-once poller를 유지한다.

## 6. event DB 스키마 (`schema.sql`)

DB `event`(`mysql.event.*`), persistence unit `event`, 단일 write 데이터소스(`spring.datasource.write`) + `transactionManager`(JPA).

| 테이블 | 컬럼 | 인덱스 · 제약 | 역할 |
|---|---|---|---|
| `outbox` | `id varchar(36)`, `transaction_id char(36)`, `aggregate_type`, `partition_key`, `payload json`, `event_type`, `domain_type`, `dispatch_type`, `status char(20)`, `retry_cnt`, timestamps | `idx_outbox_dispatch_type_status_created_at (dispatch_type, status, created_at)` | 발행 대기 이벤트. 인덱스는 폴링 쿼리(`dispatchType`+`status`, `createdAt` 정렬)에 정합 |
| `dlq` | `id varchar(26)`(ULID, `ulid-creator`), `source_id`, `event_type`, `aggregate_id`, `aggregate_type`, `transaction_id varchar(26)`, `domain_type`, `status varchar(30)`, `error_message`, `payload json` | `idx_dlq_status_created_at (status, created_at)` | consumer 처리 실패 이벤트의 재처리 대상 |
| `inbox` | `consumer_name`, `event_id` | `(consumer_name, event_id)` unique | 비멱등 consumer 처리 선점. 동일 consumer의 동시·재전달 중복을 막고, 처리 결과 Outbox write와 같은 event DB 트랜잭션에서 commit/rollback |

이 스키마는 모든 서비스의 Outbox/DLQ 기록 대상이자 poller의 폴링 대상이다(공유 계약).

## 7. 확인 필요 항목

미해결 확인/결정 항목은 [`../../TODO.md`](../../TODO.md)에서 통합 관리한다. outbox-poller 관련 항목:

- **TODO 1.12** — DLQ·FAILED Outbox 제어 API의 모듈 계층 접근 통제를 확인한다. FAILED Outbox 제어 API는 poller에 직접 접근하는 운영 도구를 대상으로 하며 게이트웨이 라우트에 추가하지 않았다.
- **TODO 4.5** — 현재 at-least-once poller를 유지하되 처리량·DB polling 부하·상태 관리 비용이 커지고 Kafka Connect 운영 역량이 확보되면 Debezium CDC Outbox 전환을 재검토한다.

## 8. 테스트 현황

| 테스트 | 검증 범위 |
|---|---|
| `OutboxEventSchedulerTest` | 폴링·발행·상태 전이 |
| `KafkaEventPublisherTest` | 메시지·헤더·목적지·발행 실패 예외 |

## 9. 컴파일 · 테스트 · CI 명령

- 컴파일: `./gradlew :outbox-poller:compileKotlin`
- 테스트: `./gradlew :outbox-poller:test`
- 서비스 CI: `./gradlew outboxPollerCi`(빌드+테스트+ArchUnit 포함)
- 전체 build/test, `bootRun`, 실행, 배포는 명시적 요청 없이 수행하지 않는다.

## 10. 변경 위험도가 높은 파일

| 파일 | 이유 |
|---|---|
| common-event `KafkaEventFactory.java` | 발행 헤더 계약(모든 소비자 영향) |
| `KafkaEventPublisher.kt` | 발행 목적지·전송·실패 처리(모든 소비자 영향) |
| `outbox-poller/.../sql/schema.sql` | 전 서비스가 공유하는 event DB 스키마·인덱스 |
| `git-config-repo/dynamic/outbox-poller.yml` | 폴링 주기/배치/재시도·트랜잭션·DB |
| 폴러 `OutboxRelayService` · `OutboxRelayConfig` | 저장소 공통 릴레이(`OutboxRelayUseCase`)와 저장소 목록 조립. 저장소 접근은 `OutboxRelayStorePort`·`DlqRelayStorePort` 구현(JPA·MongoDB 어댑터, → `COMMON.md §5.1`) |

## 11. 관련 문서와 rules

- Outbox 패턴 발행 측·이벤트 구성: [`COMMON.md §5.1`](COMMON.md)
- 루트 흐름: [`../SERVICE_FLOWS.md`](../SERVICE_FLOWS.md)(§11 Outbox/DLQ), 구조 [`../ARCHITECTURE.md`](../ARCHITECTURE.md)
- 계약/아키텍처/테스트 rules: `../../.claude/rules/{external-contracts,architecture,testing}.md`

## MongoDB 릴레이

- `MongoOutbox`는 이벤트 본문·발행 상태·재시도 시각을 표현한다. 순번은 두지 않는다([ADR-002](../decisions/ADR-002-outbox-for-kafka-delivery.md)). MongoDB 드라이버의 record 코덱을 사용해 서비스별 Spring 필드명 변환을 피한다. `active`는 새 폴러가 읽지 않지만, 이전 폴러로 되돌릴 수 있는 동안 남겨 둔다.
- 폴러 전용 계정은 `admin`에서 인증한다. 인프라 저장소의 `infra/mongo/apply-outbox-access.sh`로 역할을 적용하고, 계정은 Vault 키(`mongo.outbox-poller.username`·`password`)로 넣는다.

- 기존 MySQL 경로와 병행한다. MongoDB replica set에서 chat이 `outbox` 세 건을 함께 커밋한다. 메시지 본문과 집계는 Kafka 소비 단계에서 반영한다. 생산자에 인덱스 생성 권한을 주거나 배포 전에 `MongoOutboxAdapter.ensureIndexes`의 두 인덱스(`dispatch, status, createdAt, _id` · `status, availableAt, _id`)와 DLQ 인덱스(`dispatch, status, availableAt, _id`)를 만든다.
- 폴러는 `mysql`처럼 공용 `infrastructure/mongo.yml` 연결 템플릿을 쓴다(config name `mongo`). `outbox-poller.yml`의 최상위 `mongo.user`·`pass`(Vault 키)·`db`(admin)·`authSource`로 연결 하나를 만들고, `mongo.databases`의 각 DB(chat, notification)를 그 연결로 읽는다. DB 이름이 빈 저장소는 폴링하지 않는다. 전용 계정에는 각 DB의 outbox 조회·수정만 허용한다. 생산 서비스용 Mongo 빈(`MongoOutboxAdapter`·`MongoDlqAdapter`)은 기록·인덱스 생성 권한이 없으므로 폴러에서 띄우지 않는다. Mongo 자동 설정은 켜 두어 헬스체크가 연결을 본다.
- MySQL 과 MongoDB 는 스레드가 나뉜다. MongoDB 저장소끼리는 한 작업 안에서 차례로 처리하되 저장소마다 오류를 따로 잡아, 한 저장소가 실패해도 다른 저장소는 처리한다. 한 저장소가 느리면 다른 저장소는 그만큼 기다린다(배치 하나가 상한). MongoDB 일시 장애는 다음 주기에 재시도한다. 폴러 자체가 기동하려면 여전히 MySQL이 필요하다. 브로커와 프로세스 자원은 공유한다.
- `PENDING`이고 `availableAt`이 지난 건만 `createdAt, _id` 순으로 가져온다. 키별로 나누지 않으므로 한 키가 배치를 다 차지할 수 있고, 그때 다른 키는 다음 차례에 나간다. MySQL 과 같이 선점 표시를 남기지 않으며, 폴러는 한 대만 돌린다([ADR-002](../decisions/ADR-002-outbox-for-kafka-delivery.md)). ACK를 기록하기 전에 폴러가 종료되면 다음 폴러가 바로 다시 보낸다. 완료·실패 기록은 `PENDING`인 행에만 하고, 이미 바뀐 행이면 `lost_lease` 지표로 센다(지표 이름은 유지). 이전 버전이 문서에 남긴 `owner` 필드는 읽지 않는다. 늦은 전송 자체와 ACK 직후 종료에 따른 중복은 차단할 수 없다. 서로 다른 토픽 사이의 도착 순서도 보장하지 않는다.
- `outbox_relay_poll_errors_total`과 `outbox_relay_delivery_total`을 store(`mysql`·`chat`·`notification`)별로 확인한다. failed가 발생해도 같은 키의 뒤 건은 계속 나가므로 알람이 없으면 알아채기 어렵다. 지금은 Alertmanager와 알람 규칙이 없고 Prometheus가 폴러를 수집하지도 않아(infra 저장소 `monitoring/`) 따로 추가해야 한다. 원인을 조치한 뒤 기존 실패 폴러를 시작해 재등록하고 복구 뒤 중지한다. 이 스위치는 연결된 모든 저장소에 적용된다. PUBLISHED 보관량을 점검한다.

### 순번 제거 배포

CD는 서비스를 하나씩 배포하므로 아래 순서를 지킨다.

1. **인덱스**: 폴러는 인덱스를 만들지 않으므로 chat·notification DB에 먼저 만든다. 키 순서가 `ensureIndexes`와 같아야 나중에 생산 서비스가 기동할 때 그대로 쓴다.
   ```js
   db.outbox.createIndex({ dispatch: 1, status: 1, createdAt: 1, _id: 1 })
   ```
2. **websocket-gateway·outbox-poller**: 새 폴러는 순번이 있는 문서도 읽지만, 이전 폴러는 순번 없는 문서를 제자리에 놓지 못한다. 발행이 이어지고 `outbox_relay_poll_errors_total`이 늘지 않는지 확인한다.
3. **chat·notification**
4. **정리**: 이전 버전으로 되돌릴 일이 없어지면 두 DB의 `outbox_sequence` 컬렉션과 이전 인덱스(`dispatch, active, stream, sequence`)를 지운다.

되돌리기: 3번 전까지는 폴러만 이전 버전으로 되돌릴 수 있다. 3번 뒤에는 폴러만 되돌리면 안 된다. chat·notification을 먼저 되돌리고, 순번 없는 `PENDING`·`FAILED` 문서가 남지 않은 것을 확인한 뒤 폴러를 되돌린다.

### chat 전환과 DLQ

- 폴러를 먼저 기동하고 MongoDB 연결을 확인한다. chat 유입을 멈추고 MySQL의 chat 미발행·실패 건, Kafka lag, 발행 후 완료 대기 중인 DLQ까지 처리한 뒤 chat 설정과 앱을 전환한다. 복귀할 때도 MongoDB 쪽 대기 건부터 처리한다. 두 저장소의 DLQ ID를 서로 조회하지 않는다.
- 기존 DLQ 스위치를 켜면 `dispatch=DLQ`인 PENDING 문서를 가져온다. 브로커 ACK 후 PUBLISHED, 발행 실패 시 PUBLISH_FAILED로 기록한다. 소비자가 먼저 완료한 상태는 덮어쓰지 않는다. PUBLISH_FAILED와 CONSUME_FAILED는 원인을 확인한 뒤 별도 재처리가 필요하다.
