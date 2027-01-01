# chat — 모듈 작업 지침

이 파일은 `chat/` 안에서 코드를 작업할 때만 적용된다. 공통 규칙은 루트 `../CLAUDE.md`와 `../.claude/rules/*.md`를 따르며 여기서는 반복하지 않는다. 상세 구조·흐름·계약·근거는 [`../docs/modules/CHAT.md`](../docs/modules/CHAT.md)를 참고한다.

이 모듈의 변경은 대부분 **Kafka/Outbox/DLQ·트랜잭션 경계·Redis Key·Proto/gRPC**에 걸린다 — `../.claude/rules/git-safety.md`의 Plan Mode 우선 대상이므로 수정 전 영향 분석·계획을 먼저 제시한다.

## 모듈 역할과 적용 범위

실시간 채팅의 소유 서비스(헥사고날 멀티모듈, 실행 모듈 `chat-bootstrap`, `Main`과 `chat-contract`만 Java이고 나머지 본 코드는 코틀린). 두 서브도메인 `chatroom`·`chatmessage`를 담당한다:

1. 방 생성/수정/삭제, 입장/퇴장, 읽음 활동(activity) 갱신(REST)
2. 인기방/내 방/방 상세/메시지 목록 조회(REST, 커서 페이지네이션)
3. 메시지 저장·하드삭제(gRPC `chatmessage.v1`, `websocket-gateway`가 호출)
4. 방/메시지 이벤트의 비동기 영속(MongoDB)·캐시 복구·DLQ 처리

실시간 브로드캐스트(프론트로 STOMP push)는 이 모듈이 아니라 `websocket-gateway`의 몫이다 — chat은 저장/카운팅/캐시 후 Outbox로 `chatmessage-broadcast-event`/`chatroom-broadcast-event`를 발행할 뿐이다. `chat/`에 코드 변경이 없는 작업엔 이 파일을 적용하지 않는다.

## 핵심 아키텍처 (변경 전 반드시 이해)

**메시지·활동 쓰기는 캐시-우선 + Outbox, 영속(MongoDB)은 Kafka consumer가 비동기로 수행한다. 방 수명주기(create/update/join/leave/delete)만 요청 안에서 Mongo 에 바로 쓴다.** 이 구분을 깨지 않는다.

- 메시지 `save`·방 `activity` 는 `OutboxEventListPublishPort.publish`로 Outbox 이벤트를 발행하고 Redis 캐시를 반영한다(메시지는 MongoDB Outbox 커밋 뒤 `AfterCommitExecutor`). 이 경로에서 Mongo write를 명령 서비스가 직접 하지 않는다. 방 수명주기 명령은 `ChatRoomPersistencePort` 로 Mongo 에 바로 쓰고(실패하면 요청 실패) 그 뒤 캐시에 반영한다 — 저장을 이벤트(`ChatRoomPersisted/Updated/Joined/Leaved/DeletedEvent`)로 미루는 방식으로 되돌리지 않는다. 퇴장의 마지막 멤버 판단은 Redis Lua 의 원자적 남은 수(#337)로 한다.
- 비동기 Mongo 영속은 `chatRoomEventConsumer`/`chatMessageEventConsumer`가 받은 이벤트를 `ChatRoomEventService`/`ChatMessageEventService`가 처리하며 일어난다(방은 활동 이벤트, 메시지는 저장 이벤트).
- **메시지 저장 경로에 멤버 수 비례 쓰기를 다시 넣지 않는다.** 저장이 건드리는 멤버 상태는 작성자 하나뿐이고, 나머지는 projector 가 flush 때 한 번에 반영한다. Mongo membership 에 정렬 점수를 되살리지 않는다 — 정렬은 Redis projection 이 담당하고 membership 은 `lastMsgReadSeq` 같은 사용자 고유 상태만 갖는다.
- **내 방 정렬 projection 은 방 단위로 합쳐 반영한다.** 메시지마다 멤버 전원의 active-room ZSET 을 갱신하지 말고, `storeChatMessage.lua` 와 **같은 원자 단위**에서 `{chat}:room:activity:recent` 에 방을 올린 뒤 `ChatRoomActivityProjectionService` 가 주기적으로 한 번씩만 반영한다. 사실 기준은 Mongo(`chat_room.lastMsgSeq` + membership `lastMsgReadSeq`)이고, Redis `last_read` hash 는 projector 입력, active-room ZSET 은 **재생성 가능한 projection** 이다 — `last_read` 를 사실 원본으로 취급하지 않는다. dirty/inflight ZSET 도 내구성 큐가 아니므로 Mongo 기준 재생성 경로를 함께 유지한다. 인덱스 전체 복구는 membership 전체와 방·최신 메시지를 primary에서 batch 조회하고, 점수 계산·정렬 뒤 `chat.my-room.rebuild-limit`을 적용한다. 후보를 먼저 자르지 않는다(→ `../docs/modules/CHAT.md` §5).
- 읽기는 캐시-우선, 미스 시 `*QueryRepairService`가 Mongo 로드 + 캐시 워밍업(둘 다 **동기 대기** — cache-first라 miss 엔 줄 stale 이 없음, SWR 부적합). **미스 폭주 방어는 방·메시지 모두 2단이다: `CacheRepairPort` → `TwoStageCacheRepairAdapter`(인스턴스 안 `SingleFlight` → 분산락 시도 `CACHE_REPAIR` → 못 잡거나 Redis 오류여도 락 없이 캐시 재확인 후 조회). repair 진입점을 메서드별로 다른 방식으로 두지 않는다.** repair 조회는 쿼리마다 `chat.cache-repair.query-timeout`으로 끊고(repair 최악 시간 < `CACHE_REPAIR` lease), 목록 repair 안에서 방 repair 를 중첩하지 않으며, 일시 장애는 빈 결과·부분 목록으로 대신하지 않고 503(`ChatCacheRepairUnavailableException`)으로 올린다. 근거는 `../docs/modules/CHAT.md` 캐시 절.
- 이 흐름(§5 CHAT.md)을 우회해 컨트롤러/서비스에서 Repository·StreamBridge를 직접 부르지 않는다.

## 주요 변경 규칙

- **의존 방향 유지**: adapter-in/out → application → domain. `chat-domain`은 프레임워크 비의존(코어만). domain 객체가 Repository/Redis/Kafka를 직접 호출하지 않는다(→ `../.claude/rules/architecture.md`).
- **Command/Query 분리 유지**: `*CommandService`(쓰기) / `*QueryService`(읽기) / `*QueryRepairService`(캐시 미스 복구) / `*EventService`(비동기 영속·보상). UseCase 인터페이스(`ChatRoom/ChatMessageCommandUseCase`·`QueryUseCase`)로만 어댑터가 호출한다.
- **Port & Adapter**: 영속성은 `*PersistencePort` ↔ `Mongo*Adapter`, 캐시는 `*CachePort` ↔ `Redis*Adapter`로만. 서비스에서 Mongo Repository/RedisTemplate을 직접 주입하지 않는다. `chat-application`은 Spring Data·Redisson·Mongo 드라이버·JPA에 의존하지 않는다(ArchUnit) — 캐시 repair도 `CacheRepairPort`로 받는다.
- **트랜잭션 매니저 이름은 계약**: Mongo write 경로는 `@Transactional("chatMongoTransactionManager")`(replica-set 트랜잭션, `MongoConfig`). 발행 기록의 트랜잭션은 서비스가 연다(발행 포트·어댑터는 열지 않는다). `ChatMessageCommandService.save`는 `@Transactional("chatMongoTransactionManager")`로 이벤트 목록을 한 트랜잭션에 커밋하고(트랜잭셔널 아웃박스), `ChatRoomCommandService`는 방 쓰기가 이미 커밋됐거나(create 의 afterCommit) 트랜잭션 밖이라 활동 이벤트·캐시 보정 이벤트를 REQUIRES_NEW `TransactionTemplate` 빈(`chatMongoRequiresNewTransactionTemplate`, `MongoConfig`)으로 새로 커밋한다 — 끝난 트랜잭션에 합류하면 기록이 커밋되지 않기 때문이다. `MongoOutboxAdapter`는 세션 트랜잭션이 진행 중이 아니면 기록을 거부한다. 캐시는 커밋 뒤 `AfterCommitExecutor`로 반영한다. 이름을 바꾸거나 기본 매니저로 대체하지 않는다. `chatroom` 수명주기 명령 중 트랜잭션은 `create` 만 쓴다(캐시는 `AfterCommitExecutor` 로 커밋 뒤). 같은 제목 생성이 겹치면 WriteConflict 가 나므로 `create` 의 `@Retryable` 은 트랜잭션 바깥이어야 한다. 수정·참여·퇴장·삭제에 트랜잭션을 다시 씌우지 않는다 — 같은 방 동시 쓰기가 WriteConflict(112)로 실패한다. 여러 문서를 쓰는 퇴장은 멤버십 삭제 → 원자 연산 순서라 중간에 실패해도 다시 퇴장하면 끝까지 반영된다. 방 폐쇄는 방 문서만 바꾸고 정리는 스케줄러에 맡겨, 정리 실패가 퇴장을 막지 않는다. 어댑터에서 트랜잭션을 열지 않는다.
- **같은 메시지 ID 에서는 삭제가 저장보다 우선**: `hardDelete` 는 물리 삭제가 아니라 삭제 표식(`deleted=true`, 본문 제거)을 upsert 하고, 저장은 `_id` upsert(`$setOnInsert`)로 표식·기존 문서가 없을 때만 넣는다. 조회 후 삽입으로 되돌리지 않는다 — 그 사이 삭제가 끼어들면 취소된 메시지가 저장된다. 캐시도 `CHAT_MESSAGE_DELETED` 표식으로 늦은 캐시 반영을 막는다. 방 집계는 저장된 메시지를 처음 취소할 때만 줄인다.
- **Outbox/DLQ 흐름 보존**: 도메인 명령 → Outbox 발행 → outbox-poller → Kafka. `@Retryable`(기본 3회, backoff 100ms×2 — `chat.retry.*`로 주입) + `@Recover`→DLQ 이벤트 발행 패턴을 유지한다. 발행/영속 실패를 삼키지 말고 재시도 상태 또는 DLQ 전이를 남긴다. `ChatMessageEventService`의 멱등 처리(`DuplicateChatMessageException`은 `noRetryFor`)를 깨지 않는다.
- **캐시 폴백 유지**: 방 수정·참여는 쓰기 뒤 방 정보 캐시를 갱신하지 않고 지운다(캐시는 최신이거나 없거나). 삭제가 실패하면 `invalidateSafely`가 로그 후 `ChatRoomInfoCacheInvalidateEvent`를 Outbox 에 기록해 재시도한다. 인기방 목록은 재계산이 통째로 만드는 스냅샷이라 쓰기가 지우지 않고(생성은 바로 추가), 목록이 없으면 `warmUp`·`addToPopularIndex`가 새로 만들지 않는다. 메시지 `save`의 커밋 후 캐시 실패는 내용을 담은 `ChatMessageCacheRefillEvent`를 Outbox 에 기록해 채운다(일시 장애는 DLQ 로 보내지 않고 계속 재시도). 두 보상 경로를 제거하지 않는다.
- **Redis Key는 계약**: `common-core/RedisKey`의 `CHAT_*` enum(pattern + 인자 수)으로만 키를 만든다. hash tag `{chat}`(클러스터 슬롯 고정)를 영향 분석 없이 바꾸지 않는다. 내 방 정렬 스코어 규칙(`MyChatRoomScoreCalculator`의 unread 가중치)은 Redis active-room projection과 Mongo의 방 watermark·membership 읽음 위치를 함께 기준으로 삼는다. Mongo membership에는 정렬 score를 저장하지 않는다.
- **Kafka 토픽/바인딩은 계약**: `common-core/KafkaTopic`의 chat 항목과 `../git-config-repo/dynamic/chat-service.yml`의 `spring.cloud.stream.*`. broadcast 이벤트(`ChatMessageBroadcastEvent`/`MyChatRoomBadgeBroadcastEvent`, `chat-contract`)는 `websocket-gateway`가 역직렬화하는 payload 계약이다 — 필드/토픽 변경 시 소비자와 함께 본다(→ `../.claude/rules/external-contracts.md`).
- **gRPC 계약(`chatmessage.v1`) 변경은 external-contracts 절차**: `../protobuf/.../chatmessage/v1/chatmessage-service.proto`를 바꾸면 소비자(`websocket-gateway`)를 함께 재빌드하고 field number 재사용을 금지한다. proto 재생성: `./gradlew :protobuf:build`.
- **도메인 상태 변경은 도메인 메서드로**: 멤버십은 `ChatRoom.addMember/removeMember`, 쓰기 권한 검증은 `ChatRoom.validateWritable`(멤버 아니면 `ChatRoomMembershipNotFoundException`). 퇴장은 MongoDB 원자 연산(`removeMemberAndCloseIfEmpty`) 하나로 멤버를 빼고 남은 참여자가 없으면 같은 연산에서 방을 닫는다(`deleted=true`, `cleanupPending=true`). Redis 판단에 의존하지 않고, 캐시는 그 뒤에 지운다. 닫힌 방의 메시지·멤버십 정리는 `ChatRoomCleanupScheduler` 몫이다.
- **REST 경로·포트·DB·Kafka 설정은 원격 Config**: `../git-config-repo/dynamic/chat-service.yml`(`api-path.chat.*`, REST 8080/gRPC 18080, `mongo.*`, stream 바인딩, `chat.cache.*` TTL, `chat.scheduler.*` cron, `chat.popular-room.index-size`, `chat.retry.*`). 경로를 바꾸면 게이트웨이 route/security와 함께 검토한다.
- **Mongo 인덱스/partial filter는 계약**: `chat_room`(`idx_category_popularity {category:1, popularity:-1, _id:-1}` partial `{deleted:false}` — 인기방 정렬/커서, `title` unique partial), `chat_message`(`idx_room_created_id`), `chat_room_membership`(unique `{room_id,member_id}`, `my_rooms`). 커서 조회 성능·유니크가 걸려 있어 영향 분석 없이 바꾸지 않는다. `autoIndexCreation=true`.
- 인가/헤더 신뢰 관련 변경은 `../.claude/rules/security.md`도 함께 적용한다(§확인 필요).

## 주요 파일 안내

| 파일 | 역할 |
|---|---|
| [`chat-adapter-in/.../web/ChatRoomController.kt`](chat-adapter-in/src/main/kotlin/org/example/chat/chatroom/adapter/in/web/ChatRoomController.kt) | 방 REST 10개(popular/me/room/members/activity/create/update/delete) |
| [`chat-adapter-in/.../web/ChatMessageController.kt`](chat-adapter-in/src/main/kotlin/org/example/chat/chatmessage/adapter/in/web/ChatMessageController.kt) | 메시지 목록 조회(커서) |
| [`chat-adapter-in/.../grpc/GrpcChatMessageService.kt`](chat-adapter-in/src/main/kotlin/org/example/chat/chatmessage/adapter/in/grpc/GrpcChatMessageService.kt) | gRPC `save`/`HardDelete`, 취소/데드라인 감지 |
| [`chat-adapter-in/.../stream/KafkaChatRoomBinder.kt`](chat-adapter-in/src/main/kotlin/org/example/chat/chatroom/adapter/in/stream/KafkaChatRoomBinder.kt) · [`.../KafkaChatMessageBinder.kt`](chat-adapter-in/src/main/kotlin/org/example/chat/chatmessage/adapter/in/stream/KafkaChatMessageBinder.kt) | Kafka consumer 함수 빈(이벤트/DLQ) |
| [`chat-application/.../chatroom/application/service/ChatRoomCommandService.kt`](chat-application/src/main/kotlin/org/example/chat/chatroom/application/service/ChatRoomCommandService.kt) | 방 명령: Outbox 발행 + 캐시 동기 반영 |
| [`chat-application/.../chatroom/application/service/ChatRoomEventService.kt`](chat-application/src/main/kotlin/org/example/chat/chatroom/application/service/ChatRoomEventService.kt) | 방 이벤트 비동기 영속·캐시 복구, `@Retryable`/`@Recover`→DLQ |
| [`chat-application/.../chatmessage/application/service/ChatMessageCommandService.kt`](chat-application/src/main/kotlin/org/example/chat/chatmessage/application/service/ChatMessageCommandService.kt) | 메시지 save/hardDelete, Outbox 3종 발행 + 캐시 |
| [`chat-application/.../chatmessage/application/service/ChatMessageEventService.kt`](chat-application/src/main/kotlin/org/example/chat/chatmessage/application/service/ChatMessageEventService.kt) | 메시지 비동기 영속(멱등) + 방 카운터/watermark 갱신 |
| [`chat-application/.../chatmessage/application/port/out/ChatMessageMetricsPort.kt`](chat-application/src/main/kotlin/org/example/chat/chatmessage/application/port/out/ChatMessageMetricsPort.kt) · [`chat-adapter-out/.../chatmessage/adapter/out/metrics/MicrometerChatMessageMetricsAdapter.kt`](chat-adapter-out/src/main/kotlin/org/example/chat/chatmessage/adapter/out/metrics/MicrometerChatMessageMetricsAdapter.kt) | 메시지 Mongo 영속 계측 outbound port와 Micrometer 구현. ID를 metric tag로 추가하지 않는다 |
| [`chat-application/.../chatroom/application/service/ChatRoomActivityProjectionService.kt`](chat-application/src/main/kotlin/org/example/chat/chatroom/application/service/ChatRoomActivityProjectionService.kt) | 내 방 정렬 projection 을 방 단위로 합쳐 반영, 유실 시 Mongo 기준 재생성 |
| [`chat-adapter-out/.../cache/RedisChatRoomActivityProjectionAdapter.kt`](chat-adapter-out/src/main/kotlin/org/example/chat/chatroom/adapter/out/cache/RedisChatRoomActivityProjectionAdapter.kt) | dirty/inflight ZSET 과 projection Lua 구현 |
| [`chat-domain/.../chatroom/domain/model/ChatRoom.kt`](chat-domain/src/main/kotlin/org/example/chat/chatroom/domain/model/ChatRoom.kt) | 방 도메인(멤버십·쓰기검증·popularity) |
| [`chat-domain/.../chatroom/domain/service/MyChatRoomScoreCalculator.kt`](chat-domain/src/main/kotlin/org/example/chat/chatroom/domain/service/MyChatRoomScoreCalculator.kt) | 내 방 정렬 스코어(unread 가중치) |
| [`chat-domain/.../chatroom/domain/model/ChatRoom.kt`](chat-domain/src/main/kotlin/org/example/chat/chatroom/domain/model/ChatRoom.kt) | 인기도 산식 단일 정의처 `ChatRoom.popularity()`(현재 `msgCnt`). `ChatRoomPopularityScheduler`(기본 3시간, `chat.scheduler.popularity-refresh.cron`)가 전 방 스캔해 Mongo `popularity` 필드 bulk 갱신 + Redis zset 재구축 |
| [`chat-adapter-out/.../persistence/MongoChatMessageAdapter.kt`](chat-adapter-out/src/main/kotlin/org/example/chat/chatmessage/adapter/out/persistence/MongoChatMessageAdapter.kt) | 메시지 영속 포트 구현(MongoDB) |
| [`chat-adapter-out/.../scheduler/ChatMessageScheduler.kt`](chat-adapter-out/src/main/kotlin/org/example/chat/chatmessage/adapter/out/scheduler/ChatMessageScheduler.kt) | 캐시에서 보존 기간 초과 메시지 제거(기본 매일 03:00 / 7일, 모두 Config 주입) |
| [`chat-contract/.../chatmessage/ChatMessageBroadcastEvent.java`](chat-contract/src/main/java/org/example/contract/chatmessage/ChatMessageBroadcastEvent.java) | Kafka broadcast payload 계약(→ websocket-gateway) |
| `../git-config-repo/dynamic/chat-service.yml` | REST 경로·포트·MongoDB·Kafka 바인딩(Config Server 원격) |
| `../protobuf/src/main/proto/chatmessage/v1/chatmessage-service.proto` | gRPC `chatmessage.v1` 계약 |

## 검증 명령

- 컴파일: `./gradlew :chat:chat-application:compileKotlin`(대상 서브모듈 단위)
- 서브모듈 테스트: `./gradlew :chat:chat-application:test`, `:chat:chat-adapter-in:test`, `:chat:chat-adapter-out:test`, `:chat:chat-domain:test`
- 서비스 CI: `./gradlew chatCi`(빌드+테스트+ArchUnit 포함)
- 집계 task `:chat:test`는 대체로 빈 task다 — 서브모듈 또는 `chatCi`로 실행한다.

전체 build, 전체 test, `bootRun`, 애플리케이션 실행, 배포는 명시적 요청 없이 수행하지 않는다.

## 확인 필요 항목

확정된 결함으로 단정하지 않는다. 코드 변경 전 사용자 확인이 필요하다. 상세·근거는 [`../docs/modules/CHAT.md §16`](../docs/modules/CHAT.md)와 [`../TODO.md`](../TODO.md).

- **TODO 5.3-b** — 방별 메시지 순번 부재
- **TODO 4.7** — `LazyConnectionDataSourceProxy` 미적용 서비스 점검(chat 적용 완료)
