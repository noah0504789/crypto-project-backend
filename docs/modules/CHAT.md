# CHAT — chat 서비스 상세 기준 문서

> - **문서 상태**: 검증 완료
> - **기준 브랜치**: `main`
> - **기준 일자**: 2026-07-24
> - **검증 기준**: 실제 애플리케이션 코드 및 Config Repository(`git-config-repo/`)
> - **재검증 조건**: 아래 중 하나라도 변경되면 이 문서를 다시 검증한다.
>   - REST 경로(`git-config-repo/dynamic/chat-service.yml`의 `api-path.chat.*`) 또는 `ChatRoomController`/`ChatMessageController` 변경
>   - gRPC 계약(`protobuf/src/main/proto/chatmessage/v1/chatmessage-service.proto`) 변경
>   - Kafka 바인딩(`chat-service.yml`의 `spring.cloud.stream.*`) 또는 토픽 카탈로그(`common-core/KafkaTopic`)의 chat 항목 변경
>   - Redis 키(`common-core/RedisKey`의 `CHAT_*`) 또는 캐시 인덱스 구조 변경
>   - 도메인 모델(`ChatRoom`, `ChatMessage`, `ChatRoomCategory`, `MyChatRoomScoreCalculator`) 변경
>   - Mongo 문서/인덱스(`MongoChatRoom`, `MongoChatMessage`, `MongoChatRoomMembership`) 변경
>   - 비동기/보상 흐름(`ChatRoomEventService`, `ChatMessageEventService`, `*JpaDlqAdapter`, `ChatMessageScheduler`) 변경
>   - 방 activity projection(`ChatRoomActivityProjectionService`, `chat.room-activity-projection.*`) 변경

## 1. 문서 목적과 기준 시점

이 문서는 `chat` 서비스의 구조·요청 흐름·계약·근거를 사람과 AI가 필요할 때 찾아 읽기 위한 상세 문서다. 문서와 코드가 어긋나면 코드가 기준이다(루트 `docs/ARCHITECTURE.md` 원칙과 동일). 짧은 작업 규칙은 [`../../chat/CLAUDE.md`](../../chat/CLAUDE.md)에 있으며 여기서는 반복하지 않는다.

## 2. 모듈 역할

실시간 채팅의 소유 서비스. **채팅방(chatroom)** 과 **채팅 메시지(chatmessage)** 두 서브도메인을 담당한다. 방 생성/수정/삭제, 입장/퇴장, 읽음 활동(activity) 갱신, 인기방/내 방/방 상세/메시지 목록 조회, 그리고 메시지 저장·하드삭제를 처리한다.

외부에는 두 인터페이스를 노출한다.
- **REST**(게이트웨이 경유): 방 목록·상세·멤버십·활동 및 메시지 목록 조회. `ChatRoomController`/`ChatMessageController`.
- **gRPC**(`chatmessage.v1`, 내부 서비스용): 메시지 저장/하드삭제. `websocket-gateway`가 STOMP로 받은 메시지를 이 gRPC로 전달한다.

실시간 브로드캐스트(프론트로 STOMP push)는 chat이 아니라 `websocket-gateway`의 책임이다 — chat은 저장/카운팅/캐시 후 Outbox로 `chatmessage-broadcast-event`/`chatroom-broadcast-event`를 발행하고, websocket-gateway가 이를 소비해 push한다. 실시간 송신·실패·저장 흐름 전체는 [`../SERVICE_FLOWS.md` §8–10](../SERVICE_FLOWS.md)를 참조한다.

## 3. 실행 구조와 주요 의존성

| 구분 | 내용 |
|---|---|
| Gradle·실행 | `:chat:*` 헥사고날 멀티모듈, `:chat:chat-bootstrap`(`crypto-chat-service`). `Main`과 `chat-contract`만 Java, 나머지 본 코드는 코틀린 |
| 진입점·네트워크 | `org.example.chat.Main`, REST `8080`, gRPC `18080`, 컨텍스트 `/api/v1` |
| 저장소·인프라 | MongoDB(방·메시지·멤버십·Outbox·DLQ), Redis Cluster(조회 캐시·인덱스, `{chat}`) |
| 공통·플랫폼 | `common-actuator-webmvc`, Config Client, Eureka Client, `spring-cloud-starter-bus-kafka`, Micrometer/Prometheus |
| 원격 설정 | `chat-service,eureka-client,mongo,redis,kafka,monitoring`; 공유 `api-contract.*`는 Config Repository 루트에서 병합 |

의존성 전체 그래프는 [`docs/dependencies.md`](../dependencies.md)에서 확인할 수 있다.

## 4. 모듈 구조 (헥사고날)

두 서브도메인 `chatroom`·`chatmessage`가 계층별로 나뉜다.

| Gradle 모듈 | 계층 | 핵심 내용 | 주요 의존 |
|---|---|---|---|
| `chat-domain` | domain | `ChatRoom`, `ChatMessage`, `ChatRoomCategory`, `MyChatRoomScoreCalculator`(프레임워크 비의존) | `common-core` |
| `chat-application` | application | UseCase/Service, Port(in/out), Command/Query/Result, 이벤트·DLQ 이벤트, 매퍼, 검증, 예외 | `chat-domain`(api), `chat-contract`, `common-outbox`, `common-tx`, `common-util`. Spring Data·Redisson·Mongo 드라이버·JPA 를 직접 쓰지 않는다(ArchUnit). `@Transactional`·`@Retryable` 은 `common-outbox` 가 전이 노출하는 spring-tx·spring-retry 로 해결된다 |
| `chat-adapter-in` | adapter-in | REST(`ChatRoom/ChatMessageController`), gRPC(`GrpcChatMessageService`), Kafka 바인더(`KafkaChatRoom/ChatMessageBinder`) | `common-web`, `common-grpc-server`, `common-outbox`, `protobuf`, `chat-application` |
| `chat-adapter-out` | adapter-out | Mongo/Redis 어댑터, ObjectId 생성기, 스케줄러, infra config(Mongo/Redis/Retry/Schedule) | `common-id`, `common-web`, `common-redis`, `common-mongo`, `common-outbox-mongo`, `chat-application`, aop, caffeine |
| `chat-bootstrap` | 실행 | `Main`, `application.yml` | 위 4개 + actuator/config/eureka/bus/prometheus |
| `chat-client` | 클라이언트 | future stub으로 `CompletableFuture<GrpcResponse>`를 제공하는 gRPC 클라이언트(`ChatMessageClient`/`GrpcChatMessageClient`) | `protobuf`, `common-grpc-client`, grpc-client-starter |
| `chat-contract` | 계약 | Outbox 브로드캐스트 이벤트/페이로드(`ChatMessageBroadcastEvent`, `MyChatRoomBadgeBroadcastEvent` 등) | `common-outbox` |

의존 방향: adapter-in/out → application → domain. `chat-client`/`chat-contract`는 **소비자용 산출물**로, chat 자신이 아니라 `websocket-gateway`가 의존한다(gRPC 호출 및 broadcast 이벤트 역직렬화).

## 5. 아키텍처 핵심 — 캐시 우선 쓰기·비동기 영속·조회 projection

chat의 쓰기 경로는 **Outbox를 먼저 기록하고 Redis 캐시에 반영하며, 영속(MongoDB)은 Kafka를 통해 비동기로 수행**하는 구조다. 단, 방 수명주기 명령(create/update/join/leave/delete)은 요청 안에서 Mongo 에 바로 쓴다(§7). 이 원칙을 먼저 이해해야 나머지 절이 읽힌다.

| 원칙 | 정상 경로 | 실패·복구 |
|---|---|---|
| Outbox 우선 명령 | `ChatMessageCommandService`와 방 `activity` 는 MongoDB Outbox를 먼저 기록한다(방 수명주기 명령은 Mongo 에 바로 쓴다, §7). 방 명령은 Redis를 동기 반영하고, 메시지 `save`는 커밋 뒤 `AfterCommitExecutor`로 Redis를 반영한다 | 방 캐시는 쓰기 뒤 지우고, 삭제 실패는 무효화 Outbox 이벤트로 재시도한다. 메시지 캐시 반영 실패는 채우기 Outbox 이벤트로 재시도한다(§11) |
| Kafka 비동기 영속 | `outbox-poller`가 이벤트를 Kafka로 발행하고, `ChatRoomEventService`/`ChatMessageEventService`가 MongoDB에 실제 write한다 | EventService가 재시도한 뒤 `@Recover`에서 DLQ 이벤트를 발행한다 |
| DLQ 재처리 | `chatRoomDlqEventConsumer`/`chatMessageDlqEventConsumer`가 원래 영속 처리를 다시 수행한다 | 메시지 DLQ는 정상 처리기를 재사용해 메시지 insert와 방 `msgCnt`·`lastMsgSeq` watermark 갱신을 함께 재수행하고, `DlqRecordUseCase.complete/fail`로 결과를 남긴다 |
| 재생성 가능한 조회 projection | Mongo의 방 watermark와 membership 읽음 위치를 사실 기준으로 두고 Redis active-room을 조회용 결과로 사용한다 | 방 캐시 miss·stalled claim·active-room 인덱스 miss가 발생하면 Mongo 기준으로 다시 만든다 |

### 내 방 정렬 projection — 문제와 설계 원칙

내 방 목록은 방의 최신 활동과 사용자의 읽음 위치를 함께 반영해 정렬한다. 이 값들은 서로 다른
Mongo 컬렉션에 있다.

- 방의 사실: `chat_room.lastMsgSeq`, 최신 메시지 시각
- 사용자의 사실: `chat_room_membership.lastMsgReadSeq`
- 정렬 결과: `unread` 여부와 최신 메시지 시각을 반영한 사용자별 score

두 컬렉션의 값을 결합한 score를 Mongo 인덱스 하나만으로 직접 정렬하기는 어렵다. 기존 구조는
메시지가 저장될 때마다 방의 모든 멤버 점수를 미리 계산해 Mongo membership에 기록했다. 따라서
메시지 한 건의 처리 비용이 멤버 수에 비례하는 fan-out 비용이 됐다.

#### 문제와 초기 최적화의 한계

멤버별 갱신을 각각 수행하면 멤버 302명인 방에서 메시지 6,000건을 처리할 때 논리적으로
`302 × 6,000 = 1,812,000`건의 membership 갱신이 필요하다. 초기에는 이 갱신을 메시지별로
개별 요청해 Mongo 네트워크 왕복도 메시지당 302회, 전체 1,812,000회 발생했다.

이를 `bulkWrite` 한 번으로 묶어 네트워크 왕복을 메시지당 302회에서 1회, 전체 1,812,000회에서
6,000회로 줄였다. 하지만 bulkWrite 안의 update model 302건은 Mongo 서버에서 각각의 update
연산으로 집계된다. 즉, 네트워크 왕복은 줄었지만 논리적 갱신 대상과 Mongo 서버의 update 부하는
거의 줄지 않았다.

또 다른 문제는 `msgCnt`가 두 의미를 동시에 맡고 있었다는 점이다. `msgCnt`는 현재 보관 중인
메시지 수이면서 읽음 여부를 판단하는 기준이기도 했다. 메시지를 hard delete하면 `msgCnt`는
감소하지만, 이미 저장된 멤버별 `lastMsgReadSeq`는 그대로 남는다. 그 결과 삭제 전에는 모두
읽었던 방이 삭제 후에는 읽지 않은 방처럼 판단될 수 있었다.

#### 한 일: 방 단위 dirty projection

멤버별 점수를 메시지 저장 시점마다 갱신하지 않고, 활동이 발생한 방을 dirty로 표시한 뒤
projector가 방 단위로 정렬 결과를 계산하도록 바꿨다. 같은 방의 여러 메시지를 한 번의 flush로
합치므로, 멤버 수에 비례하는 갱신의 실행 횟수를 메시지 수에서 flush 수로 옮긴다.

Redis active-room에 멤버별 score를 쓰는 한 번의 flush 비용은 여전히 `O(members)`다. 줄어드는
것은 한 번의 flush가 멤버별로 수행하는 작업 수가 아니라, 같은 방에 대해 그 작업을 반복하는
횟수다.

```text
기존          메시지 M건 × 멤버 N명       → M × N회 갱신
변경          방별 flush F회 × 멤버 N명    → F × N회 갱신
예시          메시지 100건 · 멤버 302명 · flush 1회
              30,200회 갱신              → 302회 갱신
```

따라서 이득은 한 flush 창에 같은 방의 메시지가 얼마나 몰리는지에 비례한다. 창마다 메시지가
한 건뿐인 한산한 방은 이득이 작고 dirty 표시 비용이 추가될 수 있다. 이 구조가 모든 방의 비용을
줄이는 것이 아니라, 메시지가 집중되는 hot room의 반복 fan-out을 줄이는 구조라는 점이 중요하다.

| 설계 원칙 | 해결하는 문제 | 핵심 동작 | 보장 범위 |
|---|---|---|---|
| Dirty Set + Conflation | 메시지마다 멤버 전원의 score를 갱신하는 fan-out | 방을 dirty로 표시하고 같은 방의 연속 활동을 `roomId` 하나로 합친다 | 메시지 수가 아니라 실제 flush 횟수에 비례해 projection 실행 |
| Competing Consumers + Lease | 여러 chat 인스턴스가 같은 방을 중복 처리 | `recent → inflight` 원자 이동으로 한 인스턴스만 방을 claim한다 | lease가 유효한 동안 단일 처리자 |
| Idempotent Projection | 재처리 때 score가 중복 누적되거나 과거 상태로 회귀 | 현재 상태로 최종 score를 계산해 절대값으로 덮어쓴다 | 중복 실행을 허용하면서 결과 정합성 유지 |
| Visibility Timeout + Repair | 처리 인스턴스 종료로 방이 `inflight`에 고립 | timeout 뒤 lease를 회수하고 Mongo 사실 기준으로 projection을 재생성한다 | 장애 시 eventual repair |

#### Dirty Set + Conflation

`storeChatMessage.lua`가 메시지 캐시와 작성자의 읽음 위치를 갱신하는 같은 Redis 원자 연산에서
방을 dirty 목록에도 등록한다. projector가 처리할 방 목록은
`{chat}:room:activity:recent` ZSET이다.

이 ZSET은 메시지 큐가 아니라 방 단위로 합쳐지는 작업 목록이다. 원소의 key가 `roomId`이므로
같은 방의 메시지가 여러 번 들어와도 원소는 하나이고, score인 활동 시각만 최신 값으로 갱신된다.

```text
일반 큐       메시지 100건 → 항목 100개 → 100번 처리
recent ZSET   메시지 100건 → 방 항목 1개 → flush 1번 처리
```

메시지 저장 시 모든 멤버를 갱신하지 않는다. 방 정보가 캐시에 있으면 작성자의 `last_read`만 방 watermark까지 올리고,
나머지 멤버의 active-room score는 projector가 flush 시점의 현재 상태를 읽어 한 번에 반영한다.

#### Competing Consumers + Lease

여러 chat 인스턴스가 공유하는 dirty 목록에서 같은 방을 여러 인스턴스가 중복 처리하지 않도록
claim 경쟁을 둔다.

`claimDirtyChatRooms.lua`는 `recent`에서 방을 원자적으로 제거하고
`{chat}:room:activity:inflight`에 claim 시각과 함께 넣는다. claim에 성공한 인스턴스만 그 방을
처리하며, `inflight`의 score가 임시 소유권의 시작 시각이 된다.

방 하나의 상태 전이는 다음과 같다.

```text
저장     ZADD recent <활동시각> room        recent=[room]   inflight=[]
claim    recent → inflight 원자 이동       recent=[]       inflight=[room@claim시각]
project  멤버별 score 계산 → active-room
성공     ZREM inflight room                 recent=[]       inflight=[]
```

`recent`는 claim 시점에 이미 비워진다. 정상 완료 시 제거하는 것은 `inflight`의 방 항목 하나다.
두 ZSET의 score 의미는 다르다.

| ZSET | score | 의미 |
|---|---|---|
| `{chat}:room:activity:recent` | 활동 시각 | 오래된 dirty 방부터 처리하는 순서 |
| `{chat}:room:activity:inflight` | claim 시각 | lease 만료 여부를 판단하는 기준 |

#### Idempotent Projection

`projectChatRoomActivity.lua`는 이전 score에 변화량을 누적하지 않는다. 처리 시점의 Redis 방 정보,
최신 메시지, 멤버별 `last_read`를 다시 읽어 각 멤버의 최종 score를 계산하고
`{chat}:active-room:{memberId}`에 절대값으로 덮어쓴다.

따라서 정상 처리, lease 만료 후 재처리, 장애 복구처럼 같은 방이 여러 번 처리돼도 score가
중복 증가하지 않는다. 같은 현재 상태를 입력으로 사용하면 항상 같은 결과가 나오므로, 중복 실행은
쓰기 낭비를 만들 수는 있어도 projection의 정합성을 깨뜨리지는 않는다.

projector가 claim한 뒤 새 메시지가 들어와도 처리 시점의 최신 Redis 상태를 기준으로 계산한다.
메시지 캐시가 예외적으로 비어 계산 근거가 없을 때만 dirty 표시 시각을 보조값으로 사용한다.
`lastReadSeq`는 MAX 조건으로만 갱신해 읽음 위치가 과거로 되돌아가지 않도록 한다.

#### Visibility Timeout + Repair

`inflight`에 들어간 방은 일반 dirty 목록에서 빠져 있으므로 다른 인스턴스가 즉시 다시 claim하지
않는다. 처리 인스턴스가 비정상 종료되면 방은 `inflight`에 남는다.

lease timeout(기본 30초)을 넘긴 방은 reclaim 스케줄러가 stalled 작업으로 판단한다.
`reclaimStalledChatRooms.lua`가 해당 방의 lease를 원자적으로 회수하고, MongoDB의 방 정보·멤버십·
읽음 위치를 기준으로 projection을 재생성한다. Redis의 불완전한 중간 상태를 그대로 이어서 쓰지
않기 때문에 장애 뒤에도 `{chat}:active-room:{memberId}`를 다시 구성할 수 있다.

projection 중 예외가 발생하면 `requeueDirty`가 방을 원래 활동 시각과 함께 `recent`로 되돌리고
`inflight`에서 제거한다. 인스턴스가 종료된 경우에는 `inflight`에 남겨 두었다가 timeout 이후
`reclaimStalled`가 회수한다.

두 ZSET은 내구성 큐가 아니라 방을 모아 두는 coalescing 작업 목록이다. 목록이 유실되거나
처리 인스턴스가 죽을 수 있으므로, Mongo 기준의 projection 재생성 경로가 함께 있어야 한다.

#### `msgCnt`와 `lastMsgSeq`의 분리

보관 메시지 개수와 읽음 판정 기준을 하나의 필드로 처리하지 않도록 역할을 분리했다.

| 필드 | 의미 | hard delete 시 |
|---|---|---|
| `msgCnt` | 현재 보관 중인 메시지 수 | 감소 가능 |
| `lastMsgSeq` | 방에서 발급된 메시지 순번의 watermark | 감소하지 않음 |

읽음 여부는 `msgCnt`가 아니라 `lastMsgSeq`와 멤버십의 `lastMsgReadSeq`를 비교해 판단한다.
메시지가 hard delete되어 `msgCnt`가 감소해도 watermark는 과거로 돌아가지 않으므로, 이미 읽은
사용자의 읽음 상태가 다시 unread로 바뀌지 않는다. 삭제된 메시지의 순번도 재사용하지 않기 때문에
`lastMsgSeq - lastMsgReadSeq`는 현재 보관 중인 메시지 수와 항상 같지는 않지만, 읽음 위치를
판단하는 기준으로는 일관성을 유지한다.

hard delete는 멤버별 점수를 되돌리지 않는다. 메시지 캐시를 제거하고 방을 dirty로 표시하면
projector가 남아 있는 최신 메시지와 watermark를 기준으로 active-room projection을 다시 계산한다.

#### 메시지 영속 이벤트의 batch 처리

메시지 영속 이벤트는 Kafka batch consumer로 전환했다. 여러 이벤트를 하나의 `handleBatch` 호출과
Mongo transaction 안에서 처리한다.

- 배치를 `_id` upsert(`$setOnInsert`) 한 번으로 넣고, 실제로 upsert 된 ID 만 신규 메시지로 본다(삭제 표식·기존 메시지 제외).
- 방별 `msgCnt`, `lastMsgSeq`, `lastMsgCreatedAt` 갱신을 묶어서 처리한다.
- 중복 메시지는 insert와 방 상태 갱신에서 제외한다.

이로써 메시지마다 transaction을 열고 Mongo 저장을 호출하던 비용을 줄였다. 단, Kafka batch는
고정된 메시지 수를 보장하는 것이 아니라 소비 시점의 이벤트 묶음을 처리하는 방식이다. 실제
배치 크기는 부하와 consumer drain 속도에 따라 달라진다.

#### 읽기와 projection 복구

내 방 목록은 `{chat}:active-room:{memberId}` Redis ZSET을 먼저 조회한다. 인덱스가 없거나
캐시가 비어 있으면 `ChatRoomQueryRepairService`가 Mongo membership 전체를 읽고, 해당 방과
최신 메시지를 primary에서 batch 조회해 score를 다시 계산한다.

점수는 `(unread, lastMsgCreatedAt, roomId)` 기준으로 계산·정렬하고, 정렬이 끝난 뒤 상위
`chat.my-room.rebuild-limit`개(기본 300개)만 Redis에 재생성한다. 조회 전에 상한을 적용하면
오래된 방이 많을 때 최근 활동방이 복구 대상에서 빠질 수 있기 때문이다.

방·메시지 miss는 같은 2단 repair를 탄다(`CacheRepairPort` → `TwoStageCacheRepairAdapter`, adapter-out). 인스턴스 안에서는
`SingleFlight`로 같은 키 요청을 하나로 합치고, 그 대표만 `CACHE_REPAIR` 분산락으로 다른 인스턴스와 조율한다(§8). 두 경로
모두 cache-first이며, Mongo는 miss 복구 시에만 사용한다.

#### 측정 결과

테스트 방 1개, 멤버 302명, 초당 100건, 총 6,000건을 같은 조건에서 before/after 비교했다.
Mongo `serverStatus.opcounters`의 `insert + update`를 메시지 영속 경로의 write operation으로
집계했다.

| 지표 | Before | After | 변화 |
|---|---:|---:|---:|
| Mongo write operation | 1,824,039회 | 6,000회 | 99.67% 감소 |
| 메시지당 write operation | 304.007회 | 1.000회 | 99.67% 감소 |
| Mongo transaction commit | 6,000건 | 4,652건 | 22.5% 감소 |
| Kafka drain 완료 시간 | 389초 | 68초 | 82.5% 단축 |
| host swap-in | 46,946MB | 4,589MB | 90.2% 감소 |

After의 평균 persistence batch 크기는 `1.29건`이었다. write operation 감소는 단순히
bulkWrite로 네트워크 왕복만 줄인 결과가 아니라, 멤버별 Mongo score 저장을 제거하고 메시지
insert와 방 watermark 갱신을 batch 영속 경계로 재구성한 결과다.

`host swap-in`은 개발 호스트의 공유 자원 영향을 받는 보조 지표로만 사용했다. 응답 시간은
호스트 swap에 흔들려 이 비교의 주요 근거로 삼지 않았다. 최종 판정은 Mongo write operation,
transaction commit, Kafka drain 시간과 메시지 저장 정합성을 함께 기준으로 했다.

이 전환 뒤에도 Redis active-room projection을 한 번 flush할 때의 비용은 멤버 수에 비례한다.
변경의 효과는 이 비용을 없앤 것이 아니라, 같은 방의 여러 메시지를 한 번의 flush로 합쳐 반복
실행 횟수를 줄인 데 있다.

## 6. 주요 클래스와 책임

| 클래스 | 책임 |
|---|---|
| `ChatRoomController` | 방 REST 10개 엔드포인트(§9) |
| `ChatMessageController` | 메시지 목록 조회 1개(§9) |
| `GrpcChatMessageService` | gRPC `save`/`HardDelete`(§10), 취소/데드라인 감지 |
| `KafkaChatRoomBinder` / `KafkaChatMessageBinder` | Kafka consumer 함수 빈(이벤트/DLQ) |
| `ChatRoomCommandService` | 방 create/update/join/leave/delete — Mongo 동기 저장 + 캐시 동기 반영, activity — Outbox + 캐시(§7) |
| `ChatRoomQueryService` | 인기방/내 방/방 상세 조회(캐시-우선), lastRead·unread 계산 |
| `ChatRoomQueryRepairService` | 캐시 미스 복구(`CacheRepairPort` 2단 repair 하에 Mongo 로드 + 워밍업) |
| `ChatRoomActivityProjectionService` | dirty 방을 claim 해 내 방 정렬 projection 반영, 실패·유실 시 Mongo 기준 재생성(§5) |
| `RedisChatRoomActivityProjectionAdapter` | `ChatRoomActivityProjectionPort` 구현(dirty/inflight ZSET + projection Lua) |
| `ChatRoomActivityProjectionScheduler` | projector flush·reclaim 트리거(§15) |
| `ChatRoomEventService` | 방 이벤트 비동기 영속 + 캐시 복구, `@Retryable`/`@Recover`→DLQ |
| `ChatRoomDlqService` | 방 DLQ 이벤트 재처리 |
| `ChatMessageCommandService` | 메시지 save/hardDelete(§10), Outbox 3종 발행 + 캐시 |
| `ChatMessageQueryService` | 메시지 목록 조회(캐시-우선, 요청한 개수보다 적으면 repair) |
| `ChatMessageQueryRepairService` | 메시지 캐시 미스 복구(`CacheRepairPort` 2단 repair 하에 range 로드 + 워밍업) |
| `TwoStageCacheRepairAdapter` | `CacheRepairPort` 구현. `SingleFlight` → `DistributedLockExecutor.tryExecute`(`CACHE_REPAIR`) → 실패해도 락 없이 진행 |
| `ChatMessageEventService` | 메시지 이벤트 비동기 영속(멱등) + 방 `msgCnt`·`lastMsgSeq`·최신 메시지 시각 갱신. 멤버별 active-room score는 메시지 영속에서 갱신하지 않고 projector가 방 단위로 반영, →DLQ |
| `MyChatRoomScoreCalculator` | 내 방 정렬 스코어(안읽음 가중치) |
| `MongoChatMessageAdapter` / `MongoChatRoomAdapter` | `*PersistencePort` 구현(MongoDB) |
| `RedisChatMessageAdapter` / `RedisChatRoomAdapter` | `*CachePort` 구현(Redis Cluster) |
| `RedisCollectionRegistry`(adapter-out) | master/replica `RedisSet`/`RedisZSet` 캐싱 획득 |
| `ChatMessageScheduler` | 매일 03:00 캐시에서 7일 초과 메시지 제거(§13) |
| `ChatRoomCleanupScheduler` | 닫힌 방(`cleanupPending=true`)의 메시지 soft delete·멤버십 삭제(§7, 매일 03:00 — 100개씩 남은 방이 없을 때까지) |
| `ObjectIdChatRoomIdGeneratorAdapter` | 방 id = Mongo `ObjectId`(hex) 생성 |

## 7. 방 명령 흐름 (ChatRoomCommandService)

방 수명주기 명령(create/update/join/leave/delete)은 **요청 안에서 Mongo 에 바로 쓰고 → 캐시에 반영**한다. `activity` 만 지금처럼 Outbox(`ChatRoomActiveEvent`) + 캐시다.

| 명령 | Mongo 쓰기(요청 안) | 캐시 동기 반영 | 비고 |
|---|---|---|---|
| `create(cmd)` | `persistence.create` — 방 + 방장 멤버십(`lastMsgReadSeq` 0), 한 트랜잭션 | 커밋 뒤 `cache.addToPopularIndex`(인기방 목록에 바로 추가) + 방장 `updateLastReadSeq`·`updateActivityScore`(0) | id는 `idGenerator.generate()`(ObjectId). 방장 읽음 위치를 같은 쓰기에서 만들어 별도 활동 이벤트를 남기지 않는다 |
| `update(cmd)` | `updateRoomAndReturn` | `cache.invalidateRoom`(방 정보 삭제). 카테고리 변경이면 옛 목록에서 빼고 새 목록에 `addToPopularIndex` | Mongo에서 방 로드 → `validateHost` |
| `join(id, memberId)` | `joinMembership`(`$addToSet`, **열린 방만**) | `cache.invalidateRoom`(방 정보 삭제) | Mongo에서 방 로드 후 `addMember`. 이미 멤버면 false(no-op). 읽은 뒤 방이 닫혔으면(마지막 퇴장과 경합) 갱신이 안 돼 `ChatRoomNotFoundException` |
| `leave(id, memberId)` | 멤버십 삭제 → `leave`(findAndModify 원자 연산: 열린 방·참여 중일 때만 멤버 제거, 남은 참여자가 없으면 같은 연산에서 `deleted=true`·`deletedAt`·`cleanupPending=true`) | 커밋 뒤 방 정보 + 퇴장자 활동 무효화. 방이 닫혔으면 `cache.deleteRoom` | 조건에 맞는 방이 없으면 중복 퇴장으로 보고 후속 처리 없음(없는 방만 `ChatRoomNotFoundException`) |
| `activity(cmd)` | 없음 — Outbox `ChatRoomActiveEvent` | `updateLastReadSeq` + `updateActivityScore` | 요청이 잦아 비동기 유지 |
| `delete(id)` | `close`(열린 방만 `deleted=true`·`cleanupPending=true`) | `cache.deleteRoom` | 방 로드 후 `validateHost`, category/title/memberIds 확보. 메시지·멤버십 정리는 정리 스케줄러 몫 |

- **왜 동기인가**: 예전에는 다섯 명령이 Outbox 이벤트(`ChatRoomPersisted/Updated/Joined/Leaved/DeletedEvent`, 지금은 삭제)를 남기고 chat 자신이 `chatroom-event` 에서 다시 소비해 Mongo 에 썼다. 다른 컨텍스트에 알리는 이벤트가 아닌 자기 저장 작업 큐였고, 반영 전까지 Mongo 를 읽는 경로(`update`·`join`·`delete` 의 `findById`)가 stale 했다. 방 수명주기 쓰기는 드물어 미뤄 얻는 응답 시간 이득도 작다.
- **실패하면 요청이 실패한다**: 어댑터가 쓰기 실패를 `MongoChatPersistenceExceptionTranslator` 로 번역한다(일시 장애 = `TemporaryChatPersistenceException`). 방이 없으면 `ChatRoomNotFoundException` 그대로다.
- **트랜잭션은 생성만**: `create` 만 `@Transactional("chatMongoTransactionManager")` 로 방과 방장 멤버십을 함께 쓰고, 캐시는 `AfterCommitExecutor` 로 커밋 뒤에 반영한다(새 문서라 다른 요청과 경합하지 않는다).
- **수정·참여는 트랜잭션 없이**: 둘 다 방 문서 하나에 대한 원자 연산이다. 트랜잭션으로 묶으면 같은 방에 동시에 참여할 때 한 요청만 성공하고 나머지는 WriteConflict(112)로 실패한다(10명 동시 참여 시 9명 실패를 실제 Mongo 로 재현).
- **퇴장·삭제는 MongoDB 먼저, 정리는 스케줄러로**: 트랜잭션 없이 방 문서 하나에 대한 원자 연산으로 확정한다. 마지막 두 명이 동시에 나가도 방은 한 번만 닫히고, 폐쇄와 참여가 겹치면 먼저 반영된 쪽이 이긴다. 퇴장자 멤버십은 원자 연산 **전에** 지워, 원자 연산이 실패해도 다시 퇴장하면 처음부터 반복되고 늦게 도는 삭제가 재참여자의 새 멤버십을 지우지 않는다. 방을 닫는 연산이 `cleanupPending=true` 를 함께 남기고, `ChatRoomCleanupScheduler`(매일 03:00, 100개씩 남은 방이 없을 때까지)가 메시지 soft delete → 멤버십 삭제 → 표시 해제 순서로 정리한다. 정리는 여러 번 해도 결과가 같고, 닫힌 방은 조회에서 걸러지며 다시 참여할 수 없어 정리가 늦어도 사용자에게 보이지 않는다. 캐시는 MongoDB 확정 뒤에 지우며 Redis 실패는 보정 이벤트로 재시도한다 — MongoDB 가 실패하면 캐시는 건드리지 않는다.
- **일시 장애 분류**: 트랜잭션 안 쓰기 충돌처럼 드라이버가 `TransientTransactionError` 라벨을 붙인 실패도 일시 장애다. Spring 은 WriteConflict(112)를 `DataIntegrityViolationException` 으로 번역해 라벨 없이는 영구 실패로 보였다.
- **제목 충돌**: 요청 검증(`@UniqueChatRoomTitle`)을 통과한 동시 요청이 같은 제목으로 생성·수정하면 Mongo 제목 unique 인덱스가 막고, 어댑터가 `DuplicateChatRoomTitleException`(→ 409)으로 바꾼다. 생성은 트랜잭션 안이라 겹치는 두 번째 요청이 먼저 WriteConflict(일시 장애)를 받으므로, `create` 는 트랜잭션 바깥에서 `@Retryable`(`chat.retry.*`, 3회·100ms×2)로 다시 시도해 409 로 떨어지게 한다. 재시도 advice 는 트랜잭션 advice 바깥이다(`@EnableRetry` 기본 순서, `ChatRoomCreateRetryIntegrationTest` 로 확인).
- **이중 쓰기**: 캐시 삭제가 실패할 때만 무효화 Outbox 이벤트를 별도로 기록한다. Mongo 쓰기와 원자적이지 않지만, 보정 이벤트가 유실돼도 캐시는 조회 repair·TTL 로 회복되므로 허용한다.
- **캐시는 최신이거나 없거나**: 수정·참여는 Mongo 쓰기 뒤 방 정보 캐시를 갱신하지 않고 **지운다**(`cache.invalidateRoom`). 다음 조회가 2단 repair(§8)로 Mongo 에서 다시 채운다. 갱신 방식은 쓰기가 실패하면 보정 전까지 옛 값이 조회되고, Redis 가 AOF + 클러스터라 재시작·장애 조치 뒤에도 옛 값이 살아남아 바꿨다.
- **인기방 목록은 순위 스냅샷이다**: `PopularChatRoomRefreshService`가 주기마다 카테고리별 상위 N개로 통째로 다시 만든다. 쓰기는 목록을 지우지 않는다 — 생성은 바로 넣고(`addToPopularIndex`), 카테고리 변경은 옛 목록에서 빼고 새 목록에 넣는다. 목록이 없으면(빈 카테고리는 Redis 가 빈 zset 을 저장하지 못해 키가 사라진다, 또는 유실) 방 하나만 넣지 않고 `PopularChatRoomRefreshUseCase.rebuildIndex`로 MongoDB 에 저장된 인기도 순 상위 N개로 목록을 통째로 만든다. `warmUp`·`warmUpList`는 목록이 있을 때만 방을 넣는다.
- **캐시 폴백**: Redis 반영이 실패하면 같은 작업을 하는 보정 이벤트를 Outbox 에 기록해 재시도한다(재시도 소진은 각 `…DlqEvent`). 이벤트는 지우는 범위로 나뉜다.

  | 이벤트 | 범위 | 지우는 것 | 발행 시점 |
  |---|---|---|---|
  | `ChatRoomInfoCacheInvalidateEvent` | 방 하나(모두가 보는 정보) | 방 정보 hash, 카테고리를 옮겼으면 옛 카테고리 인기방 목록에서 그 방 | 생성·수정·참여 뒤 삭제 실패(`invalidateSafely`) |
  | `ChatRoomMemberActivityCacheInvalidateEvent` | 멤버 한 명 | 그 멤버의 읽음 위치와 그 멤버 내 방 목록의 그 방 | 읽음 위치·활동 반영 실패 |
  | `ChatRoomCacheDeleteEvent` | 방 전체 | 메시지·방 정보·모든 멤버 읽음 위치·인기방·모든 멤버 내 방 목록 | 방 삭제 뒤 정리 실패 |

  - 인기방 목록 추가(`addToPopularIndex`) 실패는 보정 이벤트 없이 로그만 남긴다. 다음 재계산까지 목록에 없을 뿐 틀린 값이 남지 않는다.
  - 옛 "다시 채워라" 보정 이벤트(`chat.room.cache.save/update/info-invalidate` + DLQ)는 제거했고, `chat.room.cache.activity-invalidate`(+ DLQ)는 `chat.room.member-activity-cache.invalidate` 로 이름을 바꿨다. 배포 전에 `chat-room` 토픽과 Outbox·DLQ 에 남은 옛 타입을 비워야 한다(매핑이 없어 소비하지 못한다).
- 이벤트 발행 실패는 `TemporaryOutboxPersistenceException`은 그대로 전파, 그 외는 `ChatRoomEventPublishException`으로 감싼다.
- 방을 찾지 못하면 `ChatRoomNotFoundException`(`update`/`join`/`leave`/`delete`).

## 8. 조회 흐름 (Query — 캐시-우선 + repair)

| 조회 | 캐시에서 보는 것 | 미스 시 |
|---|---|---|
| 방 상세 `getRoom` | `cache.findById(roomId)` | `repairRoom`(2단 repair) — Mongo `findByIdWithLatestMessage` + 워밍업. Mongo 에도 없으면 `ChatRoomNotFoundException` |
| 내 방 상세 `getMyRoom` | 방 + `lastReadSeq` | 방 미스면 `repairRoom` 후 영속 lastRead 로 조립. lastRead 만 미스면 `refreshActiveCacheSafely` 로 재적재(unread 여부로 스코어 계산) |
| 인기방 목록 `listPopularRooms` | 카테고리별 zset 인덱스(커서 유무로 first/next 분기) | 인덱스 자체 없음 → 첫 페이지는 `repairPopularRooms`가 `rebuildIndex`로 상위 N개 목록을 통째로 만든 뒤 그 페이지를 돌려준다(요청 크기가 N 보다 크면 Mongo 에서 바로 읽는다). 다음 페이지는 `repairPopularRoomsAfter`. 부분 미스 → `repairRoomsByIds` 후 원래 순서로 merge |
| 내 방 목록 `listMyRooms` | 내 활성 방 zset(커서 유무로 분기, 커서 스코어 계산) | 인덱스 자체 없음 → Mongo 재생성(아래). 부분 미스 → `repairRoomsByIds` 후 merge |
| 메시지 목록 `listMessages` | 방별 메시지 zset(커서 유무로 latest/prev). **요청한 개수를 채웠을 때만 히트다** | `repairLatest`/`repairPrev` — 2단 repair → 캐시 재확인 → Mongo range + 워밍업 → 캐시 결과와 합침 (아래 절) |
| 제목 중복 `existsByTitle` | 캐시 없음 | `persistence.existsByTitle`(Mongo 제목 unique 인덱스). 옛 Redis 제목 인덱스는 재생성 경로가 없어 키가 비면 모든 제목을 "없음"으로 답해 없앴다 |

**내 방 정렬 인덱스가 통째로 비면 Mongo 로 다시 만든다.** 정렬 키 `(unread, lastMsgCreatedAt, roomId)` 는 방 쪽 사실과 사용자 읽음 위치가 섞여 있어 Mongo 인덱스 하나로 정렬할 수 없다. 그래서 `ChatRoomQueryRepairService` 가 사용자의 membership 전체와 해당 방·최신 메시지를 primary에서 batch 조회하고, `MyChatRoomScoreCalculator` 로 계산·정렬한 **뒤** `chat.my-room.rebuild-limit`(기본 300)을 적용한다. 그 결과로 ZSET 을 통째로 심은 뒤 요청한 페이지만 잘라 돌려준다. 상한 밖의 낮은 점수 방은 cold miss 복구 인덱스에서 제외한다.

- 목록 계열의 캐시 결과는 `ChatRoomCacheLookupResult` 가 세 갈래로 구분한다: `hasNoIndex()`(인덱스 자체 없음 → 전체 repair) / `isAllHit()` / 부분 히트(miss id 만 개별 repair 후 원래 순서로 merge).
- 방 정보는 읽었지만 최신 메시지의 Redis 조회가 실패하면 메시지 필드만 비운다. 목록에서 방 하나의 Redis 조회가 실패하면 인덱스 순서와 정상 방을 유지하고, 실패한 방 ID만 부분 복구 대상으로 넘긴다.
- 조회는 커서 페이지네이션이며, 컨트롤러가 `limit+1`로 조회한 뒤 `CursorPages.from(result, limit, mapper)`로 다음 커서 유무를 판정한다.
- **메시지 캐시가 요청한 개수보다 적으면 Mongo 도 읽는다.** 원래 그만큼뿐인지 캐시에서 빠진 것인지 구분할 수 없고, 적은 채로 돌려주면 `hasNext=false` 가 되어 프론트가 스크롤을 멈춘다. 본문이 저장되기 전 메시지는 캐시에만 있으므로 두 결과를 ID 로 합친다. 대가로 메시지가 `limit` 이하인 방과 첫 메시지에 닿는 페이지는 조회마다 Mongo 를 한 번 읽는다.
- 캐시에 요청한 개수가 있으면 중간에 빠진 메시지를 조회가 알아내지 못한다. 그래서 커밋 후 캐시 반영이 실패한 메시지는 `ChatMessageCacheRefillEvent`로 다시 채운다(`ChatMessageCacheRefillService`).
- 남는 한계: 커밋과 캐시 반영 사이에 서버가 죽거나 채우기 이벤트 기록까지 실패하면 이벤트가 남지 않아, 그 메시지는 캐시가 다시 채워질 때까지 목록에서 빠질 수 있다.

### 미스 시 실제 동작 — 2단 repair

같은 키로 동시 miss 가 몰렸을 때(서버 여러 대, 서버마다 요청 여러 건):

```mermaid
sequenceDiagram
  participant A as 서버 A 요청들
  participant B as 서버 B 요청들
  participant L as 분산락 (Redis)
  participant C as Redis 캐시
  participant M as MongoDB

  A->>A: SingleFlight — 대표 1건만 진행, 나머지는 결과 대기
  B->>B: SingleFlight — 대표 1건만 진행, 나머지는 결과 대기
  A->>L: tryLock (CACHE_REPAIR)
  L-->>A: 획득
  B->>L: tryLock (대기)
  A->>C: 캐시 재확인
  C-->>A: miss
  A->>M: 조회
  A->>C: 워밍업
  A->>L: unlock
  L-->>B: 획득
  B->>C: 캐시 재확인
  C-->>B: hit — Mongo 로 가지 않는다
```

| 서버 N대 · 같은 키 요청 M건 | SingleFlight 만(이전 방) | 분산락만(이전 메시지) | 2단(현재) |
|---|---|---|---|
| DB 조회 | N | 1 | 1 (락 실패 시 최대 N) |
| Redis 락 시도 | 0 | M | N |
| 락 실패·Redis 장애 | 영향 없음 | 조회 실패 | 락 없이 진행 |

**캐시는 두 번 본다.** 1차는 `ChatMessageQueryService.listMessages`·`ChatRoomQueryService.getRoom` 등이 repair 전에, 2차는 repair 람다(`recheckAndLoad`) 안에서 본다. 다른 서버 대표가 먼저 채웠으면 2차에서 히트해 Mongo 를 타지 않는다. 대기 요청은 대표의 결과를 그대로 받는다. `cacheRepair.repair(key, () -> repairCachedMessages(cache.listLatestMessages(...), loader))` 에서 캐시 조회는 인자 자리에 있지만 람다 몸통이라 락 시도 뒤에 실행된다.

### 락 정책과 실패 동작

`DistributedLockPolicy.CACHE_REPAIR` 를 `DistributedLockExecutor.tryExecute` 로 쓴다.

| 파라미터 | 값 | 의미 |
|---|---:|---|
| `waitTimeMs` | 490 | 락 대기 예산. 이전 메시지 repair 락(100ms×4회 + 30ms×3 재시도) 합계와 같다 |
| `leaseTimeMs` | 3,000 | 보유 한도. 넘으면 자동 해제 |

- **락을 못 잡아도 조회를 실패시키지 않는다.** 대기 예산 안에 못 잡거나(`lock_contended_proceed`) Redis 오류(`lock_error_proceed`)면 락 없이 캐시 재확인 후 조회한다. 최악은 서버 수만큼의 조회다. 경로별 횟수는 Micrometer `chat.cache.repair{path}` 로 본다.
- 락 대기 중 스레드가 인터럽트되면(서버 강제 종료 등) 진행하지 않고 예외로 끝내며 `lock_interrupted` 로 센다. 네 경로 합이 락 시도 횟수다.
- 조회가 끝난 뒤 락 해제에서 Redis 오류가 나도 결과를 돌려준다(warn 로그). 못 푼 락은 `leaseTimeMs` 가 지나면 풀린다.
- Redis 가 응답하지 않을 때 `tryLock` 이 Redisson 재시도(timeout 3s, 최대 4회)만큼 늘어지지 않게, 결과를 대기 예산 + 100ms 까지만 기다리고 오류로 처리한다. 그 뒤 늦게 잡힌 락은 바로 푼다.
- 값은 측정 전 임시값이다. 예산이 repair 조회 시간보다 짧으면 다른 서버 대표가 기다리다 락 없이 진행해 조회가 다시 N회가 된다. 조회가 `leaseTimeMs`(3초)를 넘기면 락이 먼저 풀리므로, repair 조회는 아래 시간 제한으로 lease 안에서 끊는다.

### 조회 시간 제한과 503

대표의 Mongo 조회가 늘어지면 SingleFlight 로 기다리는 요청도 같이 묶인다. 대표의 조회를 끊으면 대기 요청도 같은 예외를 받고 끝나므로, 대기 요청에 따로 타이머를 두지 않는다.

- repair 가 부르는 조회(방 단건·인기방·커서·내 방 membership·방 목록, 최신 메시지 집계, 메시지 latest·prev)에 쿼리마다 `chat.cache-repair.query-timeout`(임시값 400ms, Mongo `maxTime`)을 건다. 전역 socket timeout 은 쓰기·다른 조회까지 바뀌어 쓰지 않는다.
- repair 하나는 쿼리를 최대 3개 순서대로 실행하고(내 방 재생성: membership → 방 목록 → 최신 메시지 집계), `maxTime` 은 서버 실행 시간만 재므로 쿼리마다 커넥션 풀 대기(최대 500ms)가 더 붙는다. 그래서 `3 × (query-timeout + 500ms)` 가 `CACHE_REPAIR` lease(3s) 이상이면 `ChatCacheRepairProperties` 가 기동을 막는다. lease 를 지정하면 Redisson watchdog 이 꺼져, 조회 중 락이 풀리고 다른 서버 대표가 같은 조회를 하기 때문이다. 네트워크 왕복은 이 계산 밖이라 남는 300ms 가 그 여유다.
- 목록 repair 에서 일부 방만 캐시에 없으면, 빠진 방을 방마다 2단 repair 로 다시 돌리지 않고 바깥 락 안에서 `listByIdsWithLatestMessage` 로 한 번에 읽는다. 방마다 락 왕복·대기가 붙으면 바깥 락을 쥔 시간과 대기 요청의 대기 시간이 빠진 방 수에 비례해 늘어나기 때문이다. 락 밖에서 부르는 `ChatRoomQueryService` 의 부분 miss 보충은 지금처럼 `repairRoomsByIds`(방마다 2단 repair)다.
- 시간 초과(`MongoExecutionTimeoutException`)는 `MongoChatPersistenceExceptionTranslator` 에서 일시 장애다. `TwoStageCacheRepairAdapter` 는 일시 장애를 `ChatCacheRepairUnavailableException` 으로 바꾸고, `GlobalExceptionHandler` 가 503 으로 내린다. 대표가 시간 초과되면 결과를 기다리던 요청도 같은 원인으로 503 을 받는다. 다른 `InfrastructureException` 은 500 그대로다.
- `repairRoomsByIds` 는 이 예외를 삼키지 않는다. 일부 방이 빠진 목록이 성공으로 나가지 않게 위로 올린다. 그 밖의 실패(방이 사라진 경우 등)는 지금처럼 그 방만 뺀다.
- 시간 초과 때 Mongo 를 다시 부르거나(느린 DB 에 조회를 더 얹는다) 빈 결과로 대신하지 않는다("방 없음"은 틀린 데이터).
- `findByIdWithLatestMessage` 는 이벤트·DLQ·projection 서비스도 함께 쓰므로 이 경로들의 방 단건 조회에도 같은 시간 제한이 걸린다. 번역은 바뀌지 않아 이 경로들의 예외 처리는 그대로다.

## 9. REST API 계약

베이스 `${api-path.chat.base:/chat}`, 전체 경로에 컨텍스트 `/api/v1`가 붙는다. 경로 문자열은 `git-config-repo/dynamic/chat-service.yml`의 `api-path.chat.*`에서 주입.

| 메서드 | 전체 경로 | 헤더/파라미터 | 응답 |
|---|---|---|---|
| GET | `/api/v1/chat/rooms/popular` | `category`(enum, 필수), `limit`(기본 10), 커서(`ChatRoomCursor`) | 200 `CursorPage<ChatRoomResponse>` |
| GET | `/api/v1/chat/rooms/me` | `X-User-Id`, `limit`(기본 10), 커서(`MyChatRoomCursor`) | 200 `CursorPage<MyChatRoomResponse>` |
| GET | `/api/v1/chat/room/{roomId}` | path `roomId` | 200 `ChatRoomResponse` |
| GET | `/api/v1/chat/room/{roomId}/me` | `X-User-Id`, path `roomId` | 200 `MyChatRoomResponse` |
| POST | `/api/v1/chat/room/{roomId}/members` | `X-User-Id` | 신규 멤버 201(`Location`) / 기존 204 |
| DELETE | `/api/v1/chat/room/{roomId}/members` | `X-User-Id` | 204 No Content |
| PUT | `/api/v1/chat/room/{roomId}/activity` | `X-User-Id`, `lastMsgReadSeq`, `lastMsgCreatedAtMs` | 204 No Content |
| POST | `/api/v1/chat/room` | `X-User-Id`(host), `ChatRoomCreateRequest` | 201(`Location: /home`), 동시 요청의 제목 충돌 → 409 |
| PATCH | `/api/v1/chat/room/{roomId}` | path `roomId`, `ChatRoomUpdateRequest` | 빈 body → 400, 아니면 204, 동시 요청의 제목 충돌 → 409 |
| DELETE | `/api/v1/chat/room/{roomId}` | path `roomId` | 204 No Content |
| GET | `/api/v1/chat/room/{roomId}/messages` | path `roomId`, `limit`(기본 20), 커서(`ChatMessageCursor`) | 200 `CursorPage<ChatMessageResponse>` |

- GET 조회가 캐시 repair 일시 장애(조회 시간 초과 포함)로 끝나면 503, body 는 `ErrorResponse` 다(→ §8 조회 시간 제한과 503).
- `X-User-Id`는 게이트웨이가 검증된 JWT의 `id` claim에서 주입(`common-core/HttpHeaderKey.USER_ID_VALUE`). 컨트롤러는 이 값을 그대로 신뢰한다.
- **인가**: `create`는 인증된 사용자를 host로 방 생성(게이트웨이 `hasRole(USER)`), `update`/`delete`는 `X-User-Id` → `ChatRoom.validateHost`(소유자만), 메시지 목록 조회는 `ChatRoom.validateMember`(멤버만). **방 상세**(`GET /room/{roomId}`, `ChatRoomResponse`)는 방 레벨 공개 메타데이터(per-user 데이터 없음)라 멤버십 검사 없이 공개 열람이다 — 유저별 데이터는 `GET /room/{roomId}/me`(`MyChatRoomResponse`, `X-User-Id` 필수)로 분리돼 있다.
- 검증 규칙(`ChatRoomCreateRequest`): `title` `@UniqueChatRoomTitle`+`@NotBlank`+`@Size(max=100)`, `description` `@NotBlank`+`@Size(max=2000)`, `category` `@NotNull`. 메시지는 `chat-bootstrap`이 아니라 `chat-service.yml`의 `spring.messages.basename: messages,common-validation-messages`.
- `@UniqueChatRoomTitle` → `UniqueChatRoomTitleValidator`가 `ChatRoomQueryUseCase.existsByTitle`로 확인(캐시 `existsByTitle` → 미스 시 Mongo). null/blank는 통과.

## 10. gRPC 계약 (`chatmessage.v1`)

proto: `protobuf/src/main/proto/chatmessage/v1/chatmessage-service.proto`. 서버 구현 `GrpcChatMessageService`(adapter-in). 소비자: `websocket-gateway`(`ChatMessageClient`/`GrpcChatMessageClient` 경유).

| RPC | 요청 | 응답 | 용도 |
|---|---|---|---|
| `save` | `GrpcChatMessageRequest{clientMessageId, messageId, roomId, writerId, content}` | `GrpcChatMessageResponse{success, id, ts}` | 메시지 저장(방 검증→Outbox 발행→캐시) |
| `HardDelete` | `GrpcChatMessageHardDeleteRequest{messageId, roomId, reason}` | `GrpcChatMessageHardDeleteResponse{success, messageId, deleted, alreadyDeleted, notFound}` | 같은 ID 로 삭제 표식(`deleted=true`, 본문 제거) + 처음 취소한 경우만 방 카운터 보정. 결과는 `deleted`(저장된 메시지 취소)·`alreadyDeleted`(이미 취소)·`notFound`(본문이 없어 표식만 남김) 중 하나 |

- **`save`**(`ChatMessageCommandService.save`, `@Retryable(TemporaryOutboxPersistenceException·TransactionSystemException, 3회, 무작위 backoff)`): 일시 장애 때 재시도가 한꺼번에 몰리지 않게 대기를 흩고, 재시도가 트랜잭션 바깥이라 커밋 실패(`TransactionSystemException`)도 새 트랜잭션으로 재시도한다. 커밋 결과가 불명확한 실패를 재시도하면 같은 메시지의 Outbox 행이 한 번 더 기록될 수 있다(영속은 메시지 ID로 중복을 거르고, 방송은 중복될 수 있다).
  1. Mongo에서 방 로드(`findById`) → 없으면 `ChatRoomNotFoundException`.
  2. `chatRoom.validateWritable(writerId)` — writerId가 멤버가 아니면 `ChatRoomMembershipNotFoundException`.
  3. `ChatMessage.create(messageId, roomId, writerId, content)`(messageId는 클라이언트/게이트웨이가 부여한 ObjectId).
  4. Outbox 3종 발행: `ChatMessagePersistEvent`(→`chatmessage-event`, 영속용), `ChatMessageBroadcastEvent`(→`chatmessage-broadcast-event`, websocket-gateway push용), `MyChatRoomBadgeBroadcastEvent`(→`chatroom-broadcast-event`, 뱃지용).
  5. MongoDB Outbox 트랜잭션 커밋 후 `AfterCommitExecutor`가 Redis 캐시를 저장한다(`chatMessageCachePort.save`). 실패하면 메시지 내용을 담은 `ChatMessageCacheRefillEvent`를 새 트랜잭션으로 Outbox 에 기록한다. 이 기록까지 실패해도 저장은 이미 확정됐으므로 로그만 남기고 성공으로 응답한다.
  - **발신자 ACK**는 저장 요청과 방송 두 건이 커밋됐다는 의미다. Redis 갱신을 시도한 뒤 응답하며 Kafka 발행과 본문 저장은 기다리지 않는다. 세 토픽의 도착 순서는 독립적이다.
  - **메시지 자체의 Mongo 저장은 여기서 하지 않는다.** `chatmessage-event`를 받은 `ChatMessageEventService.handleBatch`가 신규 메시지를 묶어 저장하고 방별 `msgCnt`·`lastMsgSeq`·`lastMsgCreatedAt`을 갱신한다. 중복 `messageId`는 신규 집계에서 제외한다.
- **`HardDelete`**(`hardDelete`, `@Transactional("chatMongoTransactionManager")` + `@Retryable(TemporaryChatPersistenceException, 3회)`): 게이트웨이의 저장 시간 초과 보상이다. 같은 메시지 ID 에서는 **삭제가 저장보다 우선**한다. `markDeleted` 가 `_id`·방 ID 조건으로 원자적 upsert 해 본문을 지우고 삭제 표식(`deleted=true`, `deletedAt`)을 남긴다 — 본문이 아직 없어도(저장 소비 전) 표식을 만든다. 바뀌기 전 문서가 정상 메시지일 때만 `decrementMessageCount` 한다(재시도·중복 삭제에 메시지 수가 두 번 줄지 않는다). 다른 방의 같은 ID 는 `_id` 중복으로 거절한다. Mongo 에 본문이 없어도 캐시에는 저장 요청이 먼저 반영됐을 수 있어, 커밋 뒤 캐시 삭제는 항상 한다(`hardDeleteCacheSafely`, 실패는 로그만). 캐시 삭제(`deleteChatMessage.lua`)는 메시지 ID 로 순서·본문·접근 기록에서 그 한 건만 지운다 — 같은 방의 다른 메시지(저장 대기 중인 메시지 포함)는 건드리지 않고, 본문을 찾으려고 목록을 뒤지거나 방 캐시를 비우지 않는다. `msg_cnt` 는 순서 목록에서 실제로 지워졌고 삭제 표식을 처음 남긴 삭제에서만 한 번 줄인다(중복·재시도·캐시에 없던 메시지는 그대로). 재시도 소진은 삼키지 않고 올려 gRPC `UNAVAILABLE` 로 알린다(게이트웨이가 다시 시도한다).
- 취소/데드라인: `save`/`hardDelete` 진입·완료 시 `Context.current().isCancelled()`를 검사해 `ChatMessageGrpcCancelledException`을 던진다. gRPC 예외 변환은 `GrpcChatMessageExceptionAdvice`. 저장 뒤 취소돼도 chat 은 저장을 되돌리지 않는다(저장은 남고 클라이언트는 `CANCELLED`). 저장됐을 수 있는 메시지 정리는 게이트웨이의 `DEADLINE_EXCEEDED` → `hardDelete` 몫이다.
- **계약 주의**: 이 proto는 외부 계약이다(→ `websocket-gateway`). field number 재사용 금지, 변경 시 server(chat)·client(websocket-gateway) 재빌드. 상세 절차는 `../../.claude/rules/external-contracts.md`.

## 11. Kafka 계약 (토픽·바인딩)

토픽 카탈로그: `common-core/KafkaTopic`. chat 바인딩: `chat-service.yml`의 `spring.cloud.function.definition` + `spring.cloud.stream.bindings`.

### 컨슈머 멱등 전략

| 컨슈머 이벤트 | 하는 일 | 사용한 전략 |
|---|---|---|
| `ChatRoomActiveEvent` | 멤버의 `lastMsgReadSeq` 갱신 | 동일 멤버십 ID에 `$max`로 upsert해 늦게 도착한 과거 이벤트가 값을 되돌리지 못한다. 방이 닫혔으면 반영하지 않고 정상 처리로 끝낸다(정리 끝난 방에 멤버십이 다시 생기지 않게) |
| `ChatRoomCacheDelete/InvalidateEvent`·`ChatRoomMemberActivityCacheInvalidateEvent` | 방 캐시 삭제·무효화 | 반복 삭제 허용 |
| `ChatMessagePersistEvent` | 신규 메시지 batch 저장 후 방별 `msgCnt`·`lastMsgSeq`·`lastMsgCreatedAt` 갱신 | batch 안을 `messageId`로 중복 제거하고 이미 저장된 ID를 제외한 신규 메시지만 방 상태에 반영 |
| ChatRoom DLQ 이벤트 | 원본 방 활동·캐시 처리를 재수행한 뒤 DLQ 완료 상태 반영 | 원본 도메인 자연 키 + 안정적인 `dlq_id`/`event_id` |
| `ChatMessagePersistDlqEvent` | `ChatMessageDlqService`가 정상 메시지 영속 흐름을 재수행 | 메시지 insert·신규 메시지 기준 방 watermark 증가를 동일하게 재수행 |
| `ChatMessageCacheRefillEvent` · `…DlqEvent` | 취소됐거나 방이 닫혔으면 건너뛰고, 아니면 이벤트에 담긴 내용으로 캐시를 채움 | 캐시에 이미 있으면 그대로 둔다. MongoDB 에 저장된 메시지면 방 정보 캐시를 지워 메시지 수를 두 번 세지 않는다 |

Kafka `event_id`는 추적 계약으로 함께 전달하지만, chat은 서로 다른 이벤트 ID로 같은 도메인 대상이 들어오는 경우까지 막을 수 있도록 자연 키를 멱등 기준으로 삼는다. 특히 `ChatMessagePersistEvent`는 `MongoRepository.save`가 기존 `_id`를 replace할 수 있으므로 `_id` 매칭 + `$setOnInsert` upsert(`insertIfAbsent`)로 없을 때만 넣는다. 삭제 표식이 있는 ID 도 넣지 않는다. 같은 `messageId`의 동시 소비에서는 하나만 upsert 되고, 같은 Mongo 트랜잭션의 `msgCnt`·`lastMsgSeq` 증가도 중복 소비에서 실행되지 않는다.

| 토픽 | 방향 | 이벤트 | 처리 |
|---|---|---|---|
| `chatroom-event` (`.dlq`) | chat 소비(group `chat`) | `ChatRoom*Event`(persist/update/join/leave/deleted/active) + 캐시-복구 이벤트 | `ChatRoomEventService` → Mongo/캐시. 실패→DLQ |
| `chatmessage-event` (`.dlq`) | chat 소비(group `chat`) | `ChatMessagePersistEvent` | `ChatMessageEventService` → 메시지 batch 저장 + 방 watermark. 실패→DLQ |
| `chatmessage-cache-event` (DLQ 는 `chatmessage-event.dlq`) | chat 생산(Outbox `BROADCAST`, 300ms 주기) · 소비(group `chat`) | `ChatMessageCacheRefillEvent{payload}` | `ChatMessageCacheRefillService` → 캐시 채우기. Redis·MongoDB 일시 장애는 성공할 때까지 재시도, 그 밖의 실패만 DLQ |
| `chatmessage-broadcast-event` | chat 생산(Outbox) | `ChatMessageBroadcastEvent{payload, clientMessageId}` | **websocket-gateway** 소비 → STOMP push |
| `chatroom-broadcast-event` | chat 생산(Outbox) | `MyChatRoomBadgeBroadcastEvent{payload}` | **websocket-gateway** 소비 → 뱃지 push |

- consumer 함수: `chatRoomEventConsumer`, `chatRoomDlqEventConsumer`, `chatMessageDlqEventConsumer`는 group `chat`, `ack-mode: record`, `start-offset: latest`; `chatMessageEventConsumer`는 group `chat`, `batch-mode: true`, `ack-mode: batch`, `start-offset: latest`로 batch 소비한다.
- `chatMessageCacheEventConsumer`는 group `chat`, `ack-mode: record`, `start-offset: earliest`다. 첫 이벤트를 재시도하는 동안에는 커밋된 offset 이 없어, `latest`면 재시작 때 그 이벤트를 건너뛴다. 일시 장애를 끝없이 재시도하므로 다른 이벤트를 막지 않게 토픽을 나눴다.
- 이벤트 payload는 `@JsonCreator`/`@JsonProperty` record·클래스로 직렬화 계약이다. `ChatMessageBroadcastEvent`(nested `payload`)는 websocket-gateway가 프론트로 보내는 봉투 `StompChatMessageBatchPayload{ roomId, messages[] }`와 **다르다** — 변환과 배칭은 gateway 책임(→ `docs/ARCHITECTURE.md §7.4`).
- 직접 발행이 아니라 Outbox 흐름(도메인 명령 → Outbox → outbox-poller → Kafka)을 보존한다.
- DLQ 헤더 계약: `transaction_id`, `dlq_id`(`common-core/KafkaHeaderKey`). DLQ consumer는 `event.handle(handler)` 후 `DlqRecordUseCase.complete/fail`(구현 `DlqRecordService` → `MongoDlqAdapter`).

## 12. 도메인 모델

### `ChatRoom` (`ChatRoom`)
- 필드: `id`(ObjectId hex), `hostId`, `title`, `description`, `category`, `memberIds:Set<String>`, `msgCnt`(현재 보관 메시지 수), `lastMsgSeq`(방별 단조 증가 watermark), `lastMsgId`/`lastMsgContent`/`lastMsgCreatedAt`(최신 메시지 조인 결과), `createdAt`.
- 팩토리: `create(...)`(호스트를 멤버로 시딩, `msgCnt=0`), `rehydrate(...)`(영속 복원), `rehydrateWithLatest(...)`(최신 메시지 포함 복원).
- 행위: `validateWritable(writerId)`(멤버 아니면 `ChatRoomMembershipNotFoundException`), `addMember`/`removeMember`(멱등 boolean), `hasUnread(lastReadSeq)`(`lastReadSeq < lastMsgSeq`), `popularity()`.
- **인기도 산식은 `ChatRoom.popularity()` 한 곳에만 있다** — 현재 `msgCnt` 단일 항(가중치 1.0). 인기방 zset은 실시간 증분이 아니라 **주기 재계산**으로 유지한다:
  - `ChatRoomPopularityScheduler`(기본 3시간마다)가 `PopularChatRoomRefreshService.refresh()`를 호출한다. 서비스는 카테고리별 **전 방을 스캔**해 Mongo `popularity`를 일괄 갱신하고, 상위 방의 `popularity()` 점수로 Redis zset을 재구축한다. Mongo 인기방 정렬과 커서는 저장된 `popularity` 필드(`idx_category_popularity`)를 사용한다.
  - 메시지 저장(`storeChatMessage.lua`)은 popular zset을 건드리지 않는다(방 정보가 캐시에 있을 때 `msg_cnt`·`last_msg_seq` HINCRBY만). `ChatMessageCachePort.save`는 `category` 파라미터를 받지 않는다.
  - on-read 캐시 미스 복구(`ChatRoomQueryRepairService` → `warmUpList`)도 `popularity()`로 zset을 채운다(cold start·TTL 만료 대비).
  - `popularity`는 `Math.round(room.popularity())`(Long)로 저장 — Redis zset score(double)와 소수 산식 시 경계에서 미세 오차 가능(정밀 불필요 전제). 커서(`ChatRoomCursor.lastPopularity`)는 Long 유지(프론트 API 계약 무변경).
  실행 간 zset은 다소 stale(수용). 항 추가(멤버 수·최근성 등)는 `popularity()`에 가중치만 더하면 되며 §16 참고.

### `ChatMessage` (`ChatMessage`)
- 필드: `id`(ObjectId hex), `roomId`, `writerId`, `content`, `createdAt`.
- 시간 변환은 `ServiceZoneUtils.ZONE_ID` 기준(`createdAtInstant`, `toEpochMillis`).

### `ChatRoomCategory`
- `FREE`, `STUDY`, `CRYPTO_CURRENCY`.

### `MyChatRoomScoreCalculator` (내 방 정렬 스코어)
- `unread(ms) = ms + 100_000_000_000_000L`(안읽음 가중치), `read(ms) = ms`. → 안읽은 방이 항상 상단 정렬.
- **설계 의도**: 이 스코어 산정은 엄밀히는 `ChatRoom`(및 멤버십)의 도메인 로직이라 `ChatRoom`에 두는 것이 원칙에 맞다. 다만 unread 가중치 상수·재산정 규칙을 한곳에 모아 **가독성을 높이려고 상태 없는(`private` 생성자 + `static` 메서드) 도메인 서비스로 의도적으로 분리**했다. 여전히 `chat-domain` 소속 도메인 로직이며 `ChatRoom.hasUnread`와 짝을 이룬다 — 스코어 규칙을 바꾸면 도메인 계산기와 Redis active-room projection 반영 경로를 함께 본다.

## 13. 영속성 · 스키마 (MongoDB)

DB `chat`(authSource `chat`). `MongoConfig`가 커넥션 풀(min 20/max 200), `WriteConcern.ACKNOWLEDGED`, primary read, 스네이크케이스 필드 네이밍, `chatMongoTransactionManager`(replica-set 트랜잭션)를 구성한다. `autoIndexCreation=true`.

| 컬렉션 | 인덱스 | 비고 |
|---|---|---|
| `chat_room` | `idx_category_popularity` `{category:1, popularity:-1, _id:-1}` partial `{deleted:false}`; `title` unique partial `{deleted:false}`; `cleanup_pending` partial `{cleanup_pending:true}` | soft-delete(`deleted`/`deletedAt`). `cleanupPending=true` 는 닫혔지만 메시지·멤버십 정리가 남은 방(정리 스케줄러가 해제). 인기방 정렬/커서(저장된 `popularity` 필드)·후보 풀스캔 지원. `lastMsgSeq`는 메시지 저장 때 원자 증가 |
| `chat_message` | `idx_room_created_id` `{room_id:1, created_at:-1, _id:-1}` partial `{deleted:false}` | 방별 최신/이전 커서 조회 |
| `chat_room_membership` | unique `{room_id, member_id}`; `my_rooms` `{member_id, _id:-1}` | `id = "roomId\|memberId"`, `lastMsgReadSeq`(방 watermark 기준 읽음 위치). **정렬 점수는 저장하지 않는다** — 정렬은 Redis projection 이 담당하고 이 컬렉션은 재생성 source 다 |

- 도메인 ↔ Mongo 매핑은 각 `Mongo*.fromDomain`/`toDomain`(+`toDomainWithLatest`)에서 수행.
- `lastMsgSeq`가 없는 기존 방 문서는 최초 갱신 시 현재 `msgCnt`를 시작점으로 사용한다.
- REST `ChatRoomResponse`는 보관 메시지 수인 `msgCnt`와 읽음 위치 watermark인 `lastMsgSeq`를 별도 필드로 반환한다. 클라이언트는 activity의 `lastMsgReadSeq`에 `lastMsgSeq`를 전달한다.
- `unreadMsgCnt`는 `lastMsgSeq - lastMsgReadSeq`인 watermark 거리다. hard delete된 메시지의 순번도 재사용하지 않으므로, 삭제가 섞인 구간에서는 현재 화면에 남은 미열람 메시지 개수와 다를 수 있다.
- 메시지 조회: `listLatestMessages`(정렬 desc + limit), `listMessagesBefore`(커스텀 repo `listMessagesBefore`), `findLatestMessageExcluding`(하드삭제 후 방 최신 시각 보정).
- `markDeleted`는 커스텀 repo의 findAndModify(upsert, 바뀌기 전 문서 반환)로 처리한다. 저장(`save`·`saveAll`)은 `insertIfAbsent`가 `_id` 로만 매칭하고 `$setOnInsert` 로 없을 때만 채운다(조회 후 삽입 사이에 삭제 표식이 끼어들 수 없다). 삭제 표식도 기존 문서로 취급해 넣지 않고 집계하지 않는다. 잘못된 ObjectId 문자열은 `InvalidResourceRequestException`, 그 외 Mongo 예외는 `MongoChatPersistenceExceptionTranslator`가 chat 예외(`Temporary*`/`Duplicate*` 등)로 변환한다.
- 방 id는 애플리케이션이 생성한 `ObjectId`(`ObjectIdChatRoomIdGeneratorAdapter` → `common-id/ObjectIdGenerator`).

## 14. 캐시 · 인덱스 (Redis Cluster)

키는 `common-core/RedisKey` enum으로만 생성(`keyFor(...)`가 인자 수 검증). 모든 키는 hash tag `{chat}`로 슬롯을 고정한다. `RedisCollectionRegistry`가 master/replica `RedisTemplate` 기반 `RedisSet`/`RedisZSet`을 Caffeine 캐시로 재사용한다(쓰기=master, 조회=replica zset 사용 가능).

| RedisKey | 패턴 | 자료구조 | 용도 |
|---|---|---|---|
| `CHAT_ROOM_INFO` | `{chat}:room:%s` | hash | 방 정보 캐시. `msg_cnt`와 단조 증가 `last_msg_seq`를 함께 보관. 통째로 있거나 없어야 한다 — 메시지 저장은 `id` 가 있을 때만 두 값을 올리고, `id` 가 없는 hash 는 조회가 miss 로 보고 MongoDB 로 다시 채운다 |
| `CHAT_ROOM_LAST_READ_SEQ` | `{chat}:room:%s:last_read` | hash/value | 멤버별 마지막 읽음 seq |
| `CHAT_ROOM_POPULAR_BY_CATEGORY_INDEX` | `{chat}:popular-room:%s` | zset | 카테고리별 인기방(score=popularity) |
| `CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX` | `{chat}:active-room:%s` | zset | 멤버별 내 방(score=활동 스코어, unread 가중치) |
| `CHAT_ROOM_ACTIVITY_RECENT_INDEX` | `{chat}:room:activity:recent` | zset | projector 가 처리할 방(score=활동 시각). 내구성 큐가 아닌 작업 목록 |
| `CHAT_ROOM_ACTIVITY_INFLIGHT_INDEX` | `{chat}:room:activity:inflight` | zset | claim 한 방(score=claim 시각). timeout 초과분은 Mongo 기준 재생성으로 회수 |
| `CHAT_MESSAGE_ORDER` | `{chat}:message-order:%s` | zset | 방별 메시지 순서(멤버=메시지 ID, 점수=생성 시각) |
| `CHAT_MESSAGE_BODY` | `{chat}:message-body:%s` | hash | 방별 메시지 본문(필드=메시지 ID, 값=직렬화 메시지). 목록 조회는 `listLatestChatMessages.lua`·`listChatMessagesBefore.lua` 가 순서와 본문을 한 번의 왕복으로 읽고, 같은 원자 단위에서 읽은 메시지의 접근 기록(7일 정리 기준)도 남긴다(본문이 빠진 ID 는 건너뛰고 기록하지 않는다) |
| `CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX` | `{chat}:room:%s:message-access` | zset | 방별 메시지 접근시각 인덱스(7일 정리용). 저장·조회·조회 repair 의 채우기가 모두 남긴다 |
| `CHAT_MESSAGE_DELETED` | `{chat}:deleted-message:%s` | string(TTL 10분) | 보상 삭제된 messageId. `deleteChatMessage.lua` 가 `SET NX` 로 남긴다 — 처음 남긴 삭제만 `msg_cnt` 를 줄인다(재시도·중복 삭제가 또 줄이지 않는다). 표식이 있으면 저장(`storeChatMessage.lua`)·목록 복구(`storeChatMessageList.lua`)가 그 메시지를 넣지 않는다 — 삭제보다 늦게 도는 캐시 반영·조회 repair 가 메시지를 되살리지 못한다 |

- `%s` 인자: room/message는 roomId, popular은 category, active는 memberId.

**메시지 캐시 구조 비교**(보상 삭제를 ID 한 건 삭제로 바꾸면서 일회성으로 잰 값. 같은 Redis 7.2 컨테이너·2,000건·예열 후 번갈아 측정·3회, 측정 코드는 남기지 않았다): 순서·본문 분리 + Lua 1왕복 조회를 채택했다. 조회를 두 번 왕복(ZRANGE 뒤 HMGET)하면 p95 가 +56~80% 라 탈락했다.

| 항목 | p95 변화(이전 대비) |
|---|---|
| 저장 | +3~5% |
| 최신 50건 조회(Lua 1왕복) | +14~18% |
| 과거 50건 페이지(Lua 1왕복) | −0.3~+0.8% |
| 200건 밖 삭제 | +14~16% (이전은 생성 시각 점수 조회 경로) |
| 메모리(2,000건) | +24% |

- 캐시 조회 실패의 fail-open 정책·코덱은 `common-redis`(`RedisValueCodec`, `redisChatMessageCodec` 등)에 있다.

## 15. 스케줄러 · 트랜잭션 · 재시도

- **스케줄러**(`ChatMessageScheduler`, `@Scheduled(cron="0 0 3 * * *")`): 매일 03:00, `CHAT_MESSAGE_ORDER`를 `SCAN`하며 방마다 `removeExpiredChatMessages.lua`로 가장 오래된 메시지부터 접근시각이 보존 기간(7일)을 넘긴 것을 이어서 지우고, 남길 메시지를 만나면 멈춘다. 그 뒤에 만료된 메시지가 있어도 남긴다 — 중간이나 최신 메시지만 지우면 남은 개수가 요청 개수를 채워 조회가 MongoDB 를 읽지 않는다. 접근 기록이 없는 메시지(기록을 남기지 않던 버전의 조회 repair 가 채운 것)는 MongoDB 에 있으므로 만료로 본다. 실패 시 `ChatCacheException`. `@EnableScheduling`은 `ScheduleConfig`.
- **projector**(`ChatRoomActivityProjectionScheduler`, `@Scheduled(fixedDelay)`): 각 chat 인스턴스가 `flush`와 `reclaimStalled`를 함께 실행한다. `flush-delay-ms`(기본 500ms)마다 dirty 방을 claim해 정렬 projection을 반영하고, `reclaim-delay-ms`(기본 10초)마다 `claim-timeout-ms`(기본 30초)를 넘긴 방을 최대 `reclaim-batch-size`(기본 200개)까지 Mongo 기준으로 회수한다(§5). 여러 인스턴스의 경쟁은 Redis Lua의 원자 claim·lease 갱신으로 조정한다. 장애 난 방의 실제 회수 시점은 약 30~40초이며, flush 간격은 정상 상태에서 **내 방 목록이 최신으로 올라오기까지 허용하는 지연**이다.
- **이전 MySQL 경로** — #257의 커넥션 점유와 타임아웃 측정은 MySQL Outbox를 쓰던 시점의 기록이다. 현재 chat은 DataSource를 생성하지 않는다. MongoDB 경로의 ACK 지연은 별도로 측정한다.
- **트랜잭션 경계**: 발행 기록의 트랜잭션은 서비스가 연다(발행 포트·어댑터는 열지 않는다). `ChatMessageCommandService.save`는 `@Transactional("chatMongoTransactionManager")`로 이벤트 목록을 한 트랜잭션에 커밋하고(트랜잭셔널 아웃박스), 커밋 뒤 채우기 이벤트는 새 트랜잭션으로 기록한다. `ChatRoomCommandService`는 방 쓰기가 이미 커밋됐거나(create 의 afterCommit) 트랜잭션 밖이라 활동 이벤트·캐시 보정 이벤트를 REQUIRES_NEW `TransactionTemplate` 빈(`chatMongoRequiresNewTransactionTemplate`, `MongoConfig`)으로 새로 커밋한다 — 끝난 트랜잭션에 합류하면 기록이 커밋되지 않기 때문이다. `MongoOutboxAdapter`는 세션 트랜잭션이 진행 중이 아니면 기록을 거부한다. Mongo write를 묶는 `ChatMessageCommandService.hardDelete`, `ChatMessageEventService.handle`는 `@Transactional("chatMongoTransactionManager")`를 사용한다. 방 수명주기 명령 중 `ChatRoomCommandService.create` 만 같은 매니저의 `@Transactional` 이고 캐시는 `AfterCommitExecutor` 로 커밋 뒤에 반영한다. 수정·참여·퇴장·삭제는 같은 방 동시 쓰기의 WriteConflict 를 피하려 트랜잭션 없이 쓴다(§7). cache-warm 핸들러는 같은 Mongo 매니저의 read-only 트랜잭션이다.
- **재시도/보상**: `@Retryable`(`TemporaryChatPersistenceException`/`TemporaryChatCacheException`/`TemporaryOutboxPersistenceException`, maxAttempts 3, backoff 100ms×2) + `@Recover`. 소비 이벤트의 `@Recover`는 `RuntimeException`을 받아 재시도 대상이 아닌 실패까지 각 이벤트별 DLQ 이벤트로 기록하며, DLQ 발행조차 실패하면 예외를 다시 던진다. 다섯 소비 바인딩의 `nonSkippingConsumerErrorHandler`(`common-retry`)는 소비자까지 올라온 실패(DLQ 기록 실패, 캐시 채우기의 일시 장애)를 3초마다 끝없이 재시도한다 — 기록되지 않은 배치를 건너뛰지 않기 위해서다. Mongo 장애나 반복 실패로 파티션이 지연될 수 있으므로 lag와 복구 실패 로그를 함께 확인한다.

### 15.1 메시지 Mongo 영속 지표

application의 outbound port `ChatMessageMetricsPort`가 계측 의도를 정의하고, adapter-out의
`MicrometerChatMessageMetricsAdapter`가 `MeterRegistry`로 구현한다. handler 타이머는
`KafkaChatMessageBinder` 바깥 경계에서 재시도·Mongo 트랜잭션 커밋·recover까지 포함하고, stage
타이머는 각 Mongo 작업 시간을 분리한다. Timer는 Prometheus histogram을 발행한다. 모든 태그는 아래의
고정된 저카디널리티 값만 사용하며 `roomId`·`messageId`·`txId`는 태그로 넣지 않는다.

| 논리 지표 | Micrometer 이름 | 타입 | 태그·의미 |
|---|---|---|---|
| consumer handler 전체 | `chat.message.persistence.handler` | `Timer` | `result=success\|failure`; 재시도와 transaction 종료를 포함한 event 1건의 전체 처리 시간 |
| Mongo 단계 | `chat.message.persistence.stage` | `Timer` | `stage=message_insert\|room_counter`; 메시지 insert 와 방 watermark 갱신 시간을 분리 |
| 처리 단위 메시지 수 | `chat.message.persistence.batch.messages` | `DistributionSummary` | 커밋된 batch의 신규 메시지 수 |
| 처리 단위 방 수 | `chat.message.persistence.batch.rooms` | `DistributionSummary` | 커밋된 batch의 고유 방 수 |
| 신규·중복 메시지 수 | `chat.message.persistence.messages` | `Counter` | `result=new\|duplicate`; Mongo transaction `afterCommit`에서만 증가 |
| 재시도 가능 실패 | `chat.message.persistence.retry.failures` | `Counter` | `TemporaryChatPersistenceException`이 발생한 attempt 수. retry exhausted 직전의 마지막 실패도 포함 |
| DLQ 전이 | `chat.message.persistence.dlq.transitions` | `Counter` | `result=published\|publish_failed`; recover의 DLQ 발행 결과 |
| Kafka consumer lag | Kafka binder/consumer 기본 metric | 기존 Kafka metric | 앱 custom metric을 중복 추가하지 않고 `chatmessage-event` consumer lag을 함께 본다 |

신규 수·batch/방 수는 Mongo transaction의 `afterCommit`에서 기록하므로 rollback된 쓰기는 성공
수치에 포함되지 않는다. 반면 stage Timer와 retry failure는 실패한 attempt도 의도적으로 포함한다. 이
차이로 “어느 단계에서 시간을 썼는가”와 “실제로 커밋된 쓰기량”을 분리한다.

ChatMessage 쓰기 개선 전후를 비교할 때는
[`chat/load-test/chatmessage-write`](../../chat/load-test/chatmessage-write/README.md)의
전용 측정 도구를 사용한다. `chatmessage-event`를 같은 속도로 직접 발행하고 발행 수와 Mongo 저장 수,
consumer lag 0을 함께 확인하므로 영속 경계 앞의 입력 손실을 배제한다. Mongo primary의 write operation을
측정해 WebSocket 연결·ACK·브로드캐스트의 자원 비용도 결과에서 분리한다. 이 도구는 영속 경로만 검증하며
gRPC·Outbox·Redis projector를 포함한 종단 성능의 근거로 사용하지 않는다.

### 15.2 방 activity projection 지표

application 의 `ChatRoomActivityProjectionMetricsPort` 가 계측 의도를 정의하고 adapter-out 의
`MicrometerChatRoomActivityProjectionMetricsAdapter` 가 구현한다. 태그는 고정된 저카디널리티 값만
쓰며 `roomId`·`memberId` 는 태그로 넣지 않는다.

| 논리 지표 | Micrometer 이름 | 타입 | 태그·의미 |
|---|---|---|---|
| flush 사이클 | `chat.room.activity.projection.flush` | `Timer` | claim 부터 방별 반영까지 한 주기 전체 |
| 방 처리 결과 | `chat.room.activity.projection.rooms` | `Counter` | `result=claimed\|projected\|rebuilt\|reclaimed\|discarded\|failed` |
| 방당 멤버 수 | `chat.room.activity.projection.members` | `DistributionSummary` | `source=projection\|rebuild`; 한 방을 반영할 때 갱신한 멤버 수 |
| 기존 projection 과의 차이 | `chat.room.activity.projection.score.mismatches` | `Counter` | projector 계산이 반영 전 active-room score와 다른 멤버 수. score가 실제로 변한 정상 갱신도 포함하므로 변화량의 추이를 본다 |
| dirty 적체 | `chat.room.activity.projection.dirty.backlog` | `Gauge` | flush 시점에 남아 있는 dirty 방 수 |

`score.mismatches` 는 projector 가 계산한 값이 ZSET 에 이미 있던 값과 다른 멤버 수다. 정상 갱신에서도
올라가므로 0 이 목표값이 아니라 **변화량의 추이**를 본다. `dirty.backlog` 가 계속 늘면 flush 주기나
`claim-batch-size` 가 활동량을 못 따라가는 것이다.

## 16. 확인 필요 항목

미해결 확인/결정 항목은 [`../../TODO.md`](../../TODO.md)에서 통합 관리한다. chat 관련 항목:

- **TODO 5.3-b** — 방별 순번 부재. `msgCnt` 는 비동기 핸들러에서 `$inc` 로 올라가 순번으로 쓸 수 없다(브로드캐스트 갭 감지의 선행 조건)
- **TODO 4.7** — `LazyConnectionDataSourceProxy` 미적용 서비스 점검(chat 은 적용 완료, §15)


## 17. 테스트 현황

계층별 테스트가 존재한다(세부 내용은 이 문서 검증 범위 밖, 필요 시 파일 직접 확인).

| 계층 | 테스트 | 검증 범위 |
|---|---|---|
| domain | `ChatRoomTest` | 방 도메인 규칙 |
| application | `ChatRoomCommandServiceTest`, `ChatRoomQueryServiceTest`, `ChatRoomQueryRepairServiceTest`, `ChatRoomEventServiceTest`, `ChatRoomDlqServiceTest`, `ChatMessageCommandServiceTest`, `ChatMessageQueryServiceTest`, `ChatMessageQueryRepairServiceTest`, `ChatMessageEventServiceTest`, `UniqueChatRoomTitleValidatorTest` | 방·메시지 명령/조회/복구/이벤트/DLQ 및 제목 중복 검증 |
| adapter-in | `ChatRoomControllerMvcTest`, `ChatMessageControllerMvcTest`, `GrpcChatMessageServiceTest`, `GrpcChatMessageExceptionAdviceTest`, `KafkaChatMessageBinderTest`, `KafkaChatRoomBinderTest`, `GlobalExceptionHandlerTest` | REST·gRPC·Kafka 입력 경로와 예외 응답 |
| adapter-out | `Mongo*RepositoryImplTest`/`Mongo*AdapterTest`, `RedisChatRoomAdapterTest`, `RedisChatMessageAdapterTest`, `ChatMessageSchedulerTest`, `MongoChatPersistenceExceptionTranslatorTest` | Mongo·Redis 영속성, 스케줄러, persistence 예외 변환 |

## 18. 컴파일 · 테스트 · CI 명령

- 컴파일(가장 좁게): `./gradlew :chat:chat-application:compileKotlin` 등 서브모듈 단위.
- 서브모듈 테스트: `./gradlew :chat:chat-application:test`, `:chat:chat-adapter-in:test`, `:chat:chat-adapter-out:test`, `:chat:chat-domain:test`.
- 서비스 CI(빌드+테스트+ArchUnit): `./gradlew chatCi`(루트 `build.gradle`). ArchUnit(`:common:common-arch-test:test`) 포함.
- 전체 build/test, `bootRun`, 애플리케이션 실행, 배포는 명시적 요청 없이 수행하지 않는다.

## 19. 변경 위험도가 높은 파일

| 파일 | 이유 |
|---|---|
| `protobuf/.../chatmessage/v1/chatmessage-service.proto` | gRPC 외부 계약. 변경 시 websocket-gateway 재빌드 |
| `common-core/KafkaTopic`(chat 항목) · `chat-service.yml` stream 바인딩 | 토픽·바인딩 계약. producer/consumer 타입·DLQ 함께 |
| `common-core/RedisKey`(`CHAT_*`) | 캐시 키·hash tag 계약. 인덱스 구조와 함께 |
| `chat-contract/.../ChatMessageBroadcastEvent`·`MyChatRoomBadgeBroadcastEvent` | Kafka broadcast payload 계약(→ websocket-gateway 역직렬화) |
| `Mongo*`(room/message/membership) 인덱스·partial filter | 커서 조회 성능·유니크 제약 |
| `ChatRoom`/`MyChatRoomScoreCalculator` | 도메인 불변식·정렬 스코어 규칙 |
| `git-config-repo/dynamic/chat-service.yml` | REST 경로·포트·Kafka/DB. 게이트웨이 route와 함께 봐야 함 |

## 20. 관련 문서와 rules

- 루트 구조/흐름: [`../ARCHITECTURE.md`](../ARCHITECTURE.md), [`../SERVICE_FLOWS.md`](../SERVICE_FLOWS.md)(§8–10 채팅 흐름), 코드 스타일 [`../CODE_STYLE.md`](../CODE_STYLE.md)
- 실시간 push 상대편: [`API_GATEWAY.md`](API_GATEWAY.md)(경로·헤더 전파), websocket-gateway는 별도 모듈 문서 미작성(코드: `websocket-gateway/.../adapter/in/websocket/`, `.../adapter/out/.../stomp/`)
- 계약/보안/아키텍처/테스트 rules: `../../.claude/rules/{external-contracts,security,architecture,testing}.md`
