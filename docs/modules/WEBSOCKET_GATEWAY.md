# WEBSOCKET_GATEWAY — websocket-gateway 서비스 상세 기준 문서

> - **문서 상태**: 검증 완료
> - **기준 브랜치**: `main`
> - **기준 일자**: 2026-07-25
> - **검증 기준**: 실제 애플리케이션 코드 및 Config Repository(`git-config-repo/`)
> - **재검증 조건**: 아래 중 하나라도 변경되면 이 문서를 다시 검증한다.
>   - STOMP 엔드포인트·prefix·destination(`StompConfig`, `common-core/StompDestination`, `websocket-gateway.yml`) 변경
>   - Kafka 소비 바인딩(`websocket-gateway.yml`의 `spring.cloud.stream.*`) 또는 소비 계약(`ChatMessageBroadcastEvent`, `MyChatRoomBadgeBroadcastEvent`, `WebNotificationBroadcastEvent`) 변경
>   - gRPC 소비 계약(`chatmessage.v1`, `GrpcChatMessageCommandAdapter`) 변경
>   - STOMP wire payload(`StompChatMessagePayload`, `*AckPayload`, `*BadgePayload`, `*WebNotificationPayload`) 변경
>   - 세션 위치(`LocalSessionCache`, `RedisSessionLocationAdapter`, `WebSocketSessionEventHandler`) 변경

## 1. 문서 목적과 기준 시점

이 문서는 `websocket-gateway` 서비스의 구조·요청 흐름·계약·근거를 사람과 AI가 필요할 때 찾아 읽기 위한 상세 문서다. 문서와 코드가 어긋나면 코드가 기준이다(루트 `docs/ARCHITECTURE.md` 원칙과 동일). 짧은 작업 규칙은 [`../../websocket-gateway/CLAUDE.md`](../../websocket-gateway/CLAUDE.md)에 있으며 여기서는 반복하지 않는다. 아웃바운드 wire payload 구조 요약은 [`../ARCHITECTURE.md §7.4`](../ARCHITECTURE.md)에도 있다.

## 2. 모듈 역할

프론트와 STOMP over WebSocket으로 연결되는 **실시간 게이트웨이**. 두 방향을 담당한다.

1. **인바운드(송신)**: 클라이언트의 STOMP `/msg/chat.send`를 받아 chat 서비스에 gRPC(`chatmessage.v1`)로 저장 요청하고, 결과를 ACK로 돌려준다.
2. **아웃바운드(수신·push)**: chat/notification이 Outbox로 발행한 브로드캐스트 Kafka 이벤트를 소비해, **해당 인스턴스에 연결된 사용자에게만** STOMP로 push한다.

메시지 영속·수신자 판정은 이 모듈이 아니라 chat/notification의 몫이다. websocket-gateway는 **연결·라우팅·push**만 책임진다(상태는 세션 위치 캐시뿐). gRPC 서버는 노출하지 않는다(`grpc.server.enabled: false`).

## 3. 실행 구조와 주요 의존성

| 구분 | 내용 |
|---|---|
| Gradle·실행 | `:websocket-gateway:*` 헥사고날 멀티모듈, `websocket-gateway-bootstrap`(`crypto-websocket-gateway`). `Main`만 Java, 나머지 본 코드는 코틀린 |
| 진입점·네트워크 | `org.example.websocket.gateway.Main`, 포트 `8100`, gRPC 서버 비활성 |
| 저장소·로컬 상태 | Redis Cluster(세션 위치, `{session}`), DB 없음, Caffeine 로컬 세션 |
| gRPC 클라이언트 | `chat-client`(plaintext, max inbound 16MB, `uri.discovery.chat-service`) |
| 원격 설정 | `websocket-gateway,eureka-client,kafka,redis,monitoring`; 공유 `api-contract.*`는 Config Repository 루트에서 병합 |
| 관측성 | OpenTelemetry javaagent(`copyOtelAgent`), Micrometer/Prometheus, `ws_active_sessions` |

게이트웨이는 방송 이벤트 record를 소비하며 JPA와 DataSource 설정 없이 기동한다.

의존성 전체 그래프는 [`docs/dependencies.md`](../dependencies.md)에서 확인할 수 있다.

## 4. 모듈 구조 (헥사고날)

| Gradle 모듈 | 계층 | 핵심 내용 | 주요 의존 |
|---|---|---|---|
| `websocket-gateway-application` | application | UseCase/Service, Port(in/out), Command/Result, `LocalSessionCache` | `notification-contract` |
| `websocket-gateway-adapter-in` | adapter-in | STOMP(`StompController`, `StompConfig`, 세션 이벤트), Kafka 바인더(이벤트→커맨드 변환 포함) | `websocket-gateway-application`, `chat-contract`, `notification-contract`, starter-websocket, stream-kafka |
| `websocket-gateway-adapter-out` | adapter-out | gRPC(chat), STOMP push 어댑터, Redis 세션, id 생성, metrics | `common-core/id/grpc/redis`, `chat-client`, grpc-netty/client-starter |
| `websocket-gateway-bootstrap` | 실행 | `Main`, `application.yml`, OTEL agent | 위 3개 + actuator/config/eureka/bus/prometheus |

- 서브도메인: `chatmessage`(송신·브로드캐스트), `chatroom`(뱃지), `notification`(push), `session`(위치).
- 소비 계약을 위해 adapter-in이 `chat-contract`(`ChatMessageBroadcastEvent`, `MyChatRoomBadgeBroadcastEvent`)·`notification-contract`(`WebNotificationBroadcastEvent`)에, adapter-out이 `chat-client`(gRPC)에 의존한다.

## 4-1. 채팅 메시지 경로 한눈에

**ACK 와 브로드캐스트는 갈라진다.** ACK 는 저장이 끝나면 바로 나가고, 브로드캐스트는 outbox·Kafka 를 돈다.

```mermaid
graph TB
  C(("클라이언트"))

  subgraph GW["websocket-gateway"]
    IN["clientInboundChannel"]
    CTRL["StompController<br/>@MessageMapping /chat.send"]
    ACKX["chatMessageAckExecutor"]
    ACKD["DirectStompChatMessageAckAdapter<br/>세션·구독 직접 조회"]
    KC["Kafka consumer"]
    BATCH["BatchingChatMessageBroadcastAdapter<br/>방 단위 100ms"]
    CONF["CoalescingMyChatRoomBadgeAdapter<br/>방 단위 200ms · 마지막 1건"]
    BADGED["DirectStompMyChatRoomBadgeAdapter<br/>세션·구독 직접 조회"]
    BRK["brokerChannel<br/>구독자 조회 + 1→N 확장"]
    OUT["clientOutboundChannel<br/>소켓 write"]
  end

  CHAT["chat-service"]
  MYSQL[("MySQL event.outbox")]
  POLL["outbox-poller"]
  KAFKA[["Kafka"]]

  C -->|"SEND /msg/chat.send"| IN --> CTRL
  CTRL -->|"gRPC save"| CHAT --> MYSQL
  CHAT -.->|"응답"| ACKX --> ACKD

  MYSQL --> POLL --> KAFKA --> KC
  KC --> BATCH --> BRK
  KC --> CONF --> BADGED --> OUT
  BRK --> OUT
  ACKD --> OUT
  OUT -->|"MESSAGE 프레임"| C
```

**읽는 법 셋**

- **ACK 와 뱃지는 `brokerChannel` 을 건너뛴다.** 로컬 세션·구독 ID 를 찾아 `clientOutboundChannel` 로 직접 보낸다(→ §8).
- **메시지 배칭은 `brokerChannel` 진입 직전에서 태스크 수를 줄이고, 뱃지 conflation 은 직접 전송 전에 발송 수를 줄인다.**
- **`brokerChannel` 에서 1건이 버려지면 방 전원이 못 받는다.** 확장 이전 단계이기 때문이다. `clientOutboundChannel` 은 확장 이후라 1명이다(→ [`SERVICE_FLOWS.md` §9](../SERVICE_FLOWS.md)).

## 5. 인바운드 — 메시지 송신 (STOMP → gRPC → ACK)

```mermaid
graph TB
  C(("클라이언트"))
  SEND["STOMP SEND /msg/chat.send<br/>StompChatMessageSendRequest"]
  CTRL["StompController<br/>@MessageMapping(/chat.send) · @Valid"]
  MAP["StompController.toCommand<br/>요청 → ChatMessageSendCommand"]
  SVC["ChatMessageSendService.send<br/>messageId = ObjectId 생성 (gateway-side)"]
  PORT["ChatMessageCommandPort.save"]
  GRPC["gRPC chat chatmessage.v1 save<br/>비동기 CompletableFuture"]
  RES{"결과"}
  OKACK["ChatMessageAckPort.success"]
  ERR["ChatMessageCommandException.resolveCode<br/>(gRPC 실패 코드는 어댑터가 같은 이름으로 번역)"]
  MET["recordable → metrics"]
  DL["DEADLINE_EXCEEDED<br/>→ gRPC hardDelete 보상<br/>저장됐을 수 있는 메시지 제거"]
  FAILACK["ChatMessageAckPort.failure — code 포함"]
  ACKQ["/user/queue/chat/ack"]

  C --> SEND --> CTRL --> MAP --> SVC --> PORT --> GRPC --> RES
  RES -->|"성공"| OKACK --> ACKQ
  RES -->|"실패"| ERR
  ERR --> MET
  ERR --> DL
  ERR --> FAILACK --> ACKQ
  ACKQ -.-> C
```

- 요청 검증(`StompChatMessageSendRequest`): `clientMessageId`/`roomId`/`writerId` `@NotBlank`, `content` `@NotBlank`+`@Size(max=1000)`. STOMP 예외는 `StompChatMessageExceptionHandler`.
- **messageId는 게이트웨이가 gRPC 호출 전에 생성**(`ChatMessageSendService`가 `MessageIdGeneratePort` → `MessageIdGenerateAdapter` → `ObjectIdGenerator`로 만든다. 입력 경로가 늘어도 생성 규칙은 한 곳이다)해 클라이언트가 `clientMessageId`로 상관(correlate)할 수 있게 한다.
- **DEADLINE_EXCEEDED 보상**: 저장 응답이 데드라인을 넘기면 메시지가 chat에 저장됐을 수 있으므로 `hardDelete`(reason=save timeout)로 되돌린다(중복/유령 메시지 방지). chat 은 본문이 아직 없어도 삭제 표식을 남겨 뒤늦은 저장을 막는다. hardDelete 가 일시적으로 실패하면(`UNAVAILABLE`·`DEADLINE_EXCEEDED`·`RESOURCE_EXHAUSTED`) 같은 messageId·roomId 로 최대 3번(200ms·400ms 간격, `chatMessageAckExecutor`) 다시 보낸다. 삭제는 같은 ID 에서 멱등이라 응답만 유실돼도 안전하다. 최종 실패와 재시도 대상이 아닌 실패는 로그+metrics(`hardDelete` 실패 카운터)만 남긴다. 실패 ACK 는 재시도를 기다리지 않는다. 한계: 삭제 요청이 chat 에 닿기 전에 게이트웨이가 종료되면 표식이 남지 않는다(TODO 5.16).
- 저장은 `chatmessage.v1` gRPC 계약(→ [`CHAT.md §10`](CHAT.md)). ACK/실패코드는 프론트 계약.
- 실패 해석: `GrpcChatMessageCommandAdapter`가 gRPC 실패를 `ChatMessageCommandException`(`ChatMessageCommandFailureCode`)으로 번역한다. application 은 gRPC 타입을 모르고, 코드 이름은 gRPC 와 같아 실패 ACK `errorCode`·metrics `code` 태그 값은 그대로다.

## 6. 아웃바운드 — 브로드캐스트 push (Kafka → STOMP)

`KafkaWebsocketGatewayBinder`는 채팅 메시지·방 배지·웹 알림을 각각 Kafka consumer로 등록한다. 세 consumer 모두 **인스턴스별 고유 group**(`...-${app.instance-id}`)·`concurrency: 2`·`ack-mode: record`를 사용한다. 따라서 모든 gateway 인스턴스가 같은 이벤트를 받아 자신의 로컬 세션에만 전달한다.

### 6.1 소비 모델과 전달 대상

| consumer | 소비 토픽 | 이벤트 | 로컬 전달 대상 |
|---|---|---|---|
| `chatMessageBroadcastEventConsumer` | `chatmessage-broadcast-event` | `ChatMessageBroadcastEvent{payload, clientMessageId}` | 해당 방을 구독한 로컬 세션의 `/topic/chat/{roomId}` |
| `myChatRoomBadgeBroadcastEventConsumer` | `chatroom-broadcast-event` | `MyChatRoomBadgeBroadcastEvent` | 로컬 사용자 세션의 `/user/queue/chat/badge` |
| `webNotificationBroadcastEventConsumer` | `web-notification-broadcast-event` | `WebNotificationBroadcastEvent` | 로컬 수신자 세션의 `/user/queue/notification` |

세 consumer는 모든 인스턴스가 처리해야 하므로 인스턴스별 group을 사용한다. 공유 `(consumer_name,event_id)` Inbox는 사용하지 않는다. 한 인스턴스가 이벤트를 선점하면 다른 인스턴스의 로컬 세션 전송이 차단되기 때문이다.

Kafka `event_id`는 로그와 추적에 사용한다. STOMP 전송은 DB 트랜잭션으로 원자화할 수 없으므로 서버 측 exactly-once를 보장하지 않는다. 중복은 이벤트 성격에 따라 클라이언트가 안정적인 `messageId` 또는 `notificationId`로 제거하고, 알림은 영속 알림함 REST 조회로 상태를 보정한다.

### 6.2 채팅 메시지 브로드캐스트

```text
Kafka 이벤트
  → KafkaWebsocketGatewayBinder.toCommand
  → LocalSessionCache.hasLocalSubscriber(roomId)
  → 방별 100ms 배칭
  → brokerChannel
  → /topic/chat/{roomId} 구독 세션으로 확장
```

- 이벤트에는 멤버 목록을 넣지 않는다. `SUBSCRIBE`·`UNSUBSCRIBE` 때 `LocalSessionCache`가 관리하는 방별 구독 레지스트리로 `hasLocalSubscriber(roomId)`를 판정한다. 멤버 목록을 이벤트에 넣으면 outbox 행 크기가 방 크기에 비례하기 때문이다.
- `/topic/chat/{roomId}`로 나가는 wire는 `StompChatMessageBatchPayload{roomId, messages[]}` 봉투다(§8). 한 건만 담겨도 같은 봉투 형식을 사용한다.
- 방별 100ms 시간창으로 묶는 것은 **메시지를 버리는 것이 아니라 프레임 수를 줄이는 것**이다. 전달 메시지 수와 구독자 확장(×N)은 변하지 않지만, `brokerChannel`에 제출하는 태스크와 `clientOutboundChannel` 프레임 수가 줄어든다.
- 근거와 수치는 [부하테스트 문서 §3-0](../../chat/load-test-results/chatmessage/websocket-gateway/README.md)에 정리돼 있다.

### 6.3 방 배지

```text
Kafka 이벤트
  → LocalSessionCache.hasUser(userId)
  → 방별 200ms conflation
  → 최신 상태 1건만 유지
  → 로컬 세션별 /user/queue/chat/badge 직접 전송
```

- 배지는 메시지 내용이 아니라 상태 알림이다. 따라서 200ms 구간의 마지막 1건만 남기고 이전 상태는 버린다(`CoalescingMyChatRoomBadgeAdapter` → `DirectStompMyChatRoomBadgeAdapter`). 메시지 브로드캐스트와 달리 전달 메시지 수를 보존해야 하는 경로가 아니다. 방마다 마지막으로 보낸 시각을 최대 10,000개 방까지 기억하고, 그보다 오래된 배지가 늦게 오면 버린다(`chat.badge.stale`).
- 이 최적화가 가능한 이유는 payload(`StompMyChatRoomBadgePayload{roomId, lastMsgContent, lastMsgCreatedAt}`)에 개인별 값이 없기 때문이다. 개인별 필드가 추가되면 방 단위 conflation을 재검토해야 한다.
- 로컬 세션이 없는 멤버는 정상 skip(`chat.badge.direct.skipped`)이다. 세션은 있지만 뱃지 구독 ID가 없거나 전송에 실패한 경우만 `chat.badge.direct.failed`로 센다.
- 도입 당시 뱃지는 broker 태스크의 98.8%(6,400/초)를 차지했고 broker 거절 75,694건의 주원인이었다(PR #263).

배칭과 conflation은 맵과 전용 스케줄러로 구현했다. Kafka consumer 콜백이 블로킹이라 WebFlux의 `Flux.sample`을 그대로 사용할 수 없기 때문이다. 현재는 전역 타이머 하나가 단일 스레드로 전 방을 순회한다. 방 수가 늘어나면 `chat.badge.flush`와 드레인 건수를 기준으로 타이머 분산·병렬화를 검토한다(PR #281).

### 6.4 웹 알림

웹 알림은 `LocalSessionCache.hasUser(receiverId)`로 대상 사용자가 이 인스턴스에 연결돼 있는지 확인한 뒤 `/user/queue/notification`으로 전송한다. 연결된 인스턴스가 없으면 skip한다.

알림은 `notificationId`를 기준으로 클라이언트에서 중복 제거하고, 누락이나 재연결 이후 상태는 영속 알림함 REST 조회로 보정한다.

### 6.5 전달 보장과 한계

- 세 consumer는 DLQ 소비·재시도가 없고 `ack-mode: record`다. STOMP executor 큐가 포화하면 push 태스크가 거절될 수 있으며, `stomp.executor.rejected{pool,kind}`의 `kind`로 브로드캐스트·ACK·뱃지를 구분한다.
- 배칭·conflation은 Kafka offset이 실제 STOMP 전송보다 먼저 commit될 수 있다. 인스턴스가 중간에 종료되면 버퍼의 이벤트는 전달되지 않는다. 뱃지는 방 목록 재조회로, 메시지는 방 재진입 시 Mongo 조회로 회복할 수 있어 이 비용을 허용한다.
- 회복 경로가 없는 ACK에는 배칭·conflation을 적용하지 않는다.
- 이 경로는 durable 영속 경로와 구분되는 best-effort push다. 현재 wire payload에 방별 순번이 없어 클라이언트가 유실을 감지해 즉시 재조회할 수 없다. 재연결은 재구독만 수행하므로, 유실된 메시지는 방 재진입이나 새로고침 전까지 보이지 않는다(→ **TODO 5.5**).

## 7. 세션 위치 관리

세션 위치는 **이 인스턴스의 실제 연결 상태**와 **클러스터 전체에서의 위치 정보**를 나눠 관리한다. 두 저장소 모두 `WebSocketSessionEventHandler`가 STOMP 세션 이벤트에 맞춰 갱신한다.

| 범위 | 저장소 | 관리 기준 | 용도 |
|---|---|---|---|
| 로컬 | `LocalSessionCache` (`ConcurrentHashMap`) | 이 인스턴스에 연결된 세션·구독 | 로컬 push 대상 판정, 방 구독자 조회, ACK·뱃지 직접 전송 |
| 전역 | `RedisSessionLocationAdapter` (`SessionLocationPort`) | `userId`·`sessionId`와 `serverId`의 매핑 | 사용자가 연결된 인스턴스 위치 기록 및 만료 관리 |

### 7.1 로컬 세션·구독 레지스트리

`LocalSessionCache`는 캐시 축출을 전제로 한 Caffeine 캐시가 아니라, STOMP 세션 생명주기를 그대로 반영하는 네 개의 `ConcurrentHashMap`으로 구성된 인메모리 레지스트리다.

- `sessionId → userId`: 세션의 사용자 식별
- `userId → Set<sessionId>`: 한 사용자의 다중 세션 추적
- `sessionId → 구독 정보`: 방 구독과 ACK·뱃지 구독 ID 보관
- `roomId → Set<sessionId>`: 방별 로컬 구독 세션 조회

수명은 connect·subscribe·unsubscribe·disconnect 이벤트가 결정한다. 따라서 임의의 상한 축출을 적용하면 실제 연결은 살아 있는데 로컬 레지스트리만 사라지는 불변식 위반이 발생한다. 예를 들어 방 구독 정보가 축출되면 구독자가 있는데도 없다고 판단하고, 세션의 구독 정보가 축출되면 방 인덱스와의 대응이 깨져 종료된 세션이 방에 남을 수 있다. 마지막 구독자가 빠지면 방 키를, 마지막 세션이 빠지면 사용자 키를 정리한다.

이 레지스트리는 **현재 인스턴스에 연결된 세션만** 가진다.

- `hasUser`: 해당 사용자의 로컬 세션 존재 여부를 확인해 뱃지·알림 push 대상을 판단한다.
- `hasLocalSubscriber`: 해당 방에 로컬 구독 세션이 있는지 확인해 브로드캐스트 대상을 판단한다.
- 구독 ID 조회: ACK·뱃지를 `clientOutboundChannel`로 직접 전송할 때 세션별 목적지 구독 ID를 헤더에 넣는 근거가 된다.

`ws_local_sessions`·`ws_local_subscribed_rooms` 게이지로 레지스트리 크기를 노출한다. `ws_active_sessions`와 차이가 커지면 세션 정리 누락을 의심할 수 있다.

### 7.2 전역 세션 위치

`RedisSessionLocationAdapter`는 Redis hash에 세션 위치를 기록한다.

- 키: `{session}:user:{userId}`
- 필드: `sessionId`
- 값: `serverId`
- 기본 TTL: 3분

이 정보는 세션이 어느 gateway 인스턴스에 연결됐는지 나타내는 전역 위치 정보다. 실제 STOMP push 대상과 구독 ID 조회는 각 인스턴스의 `LocalSessionCache`를 기준으로 수행한다.

- **save**: connect 시 `sessionId → serverId`를 기록하고 hash TTL을 갱신한다.
- **refreshTtl**: subscribe 시 해당 사용자 세션 위치의 TTL을 갱신한다. 모든 메시지마다 갱신하지는 않는다.
- **deleteIfServerMatches**: disconnect 시 현재 값이 자신의 `serverId`일 때만 삭제한다. 같은 세션 ID가 재접속으로 갱신된 뒤 이전 연결의 disconnect 이벤트가 새 연결 정보를 지우는 레이스를 막는다. hash가 비면 키도 삭제한다.

### 7.3 세션 이벤트 흐름

```text
CONNECT
  → 세션·사용자 식별 검증
  → LocalSessionCache.register
  → RedisSessionLocationAdapter.save(+TTL)

SUBSCRIBE
  → 로컬 구독·구독 ID 등록
  → RedisSessionLocationAdapter.refreshTtl

UNSUBSCRIBE
  → subscriptionId 기준 로컬 구독 제거
  → 방의 마지막 세션이면 방 인덱스 정리

DISCONNECT
  → RedisSessionLocationAdapter.deleteIfServerMatches
  → LocalSessionCache.remove(구독 정보 포함)
  → ws_active_sessions 갱신
```

### 7.4 핸드셰이크 인증과 관측

`StompConfig`의 `determineUser`는 `X-User-Id` 헤더로 `Principal`을 만든다. 헤더가 없으면 연결을 거부한다. 이 헤더는 업스트림의 게이트웨이·oauth2-client 핸드셰이크 필터가 주입하며, 웹소켓 토큰 전달 방식은 TODO 1.5와 연결된다.

## 8. STOMP 계약 (프론트·부하테스트 의존)

이 절의 endpoint·prefix·destination·payload는 프론트와 `websocket-gateway/k6`가 함께 사용하는 외부 계약이다. destination이나 payload를 바꾸면 서버만 수정할 수 없으므로, 변경 전에 [`external-contracts.md`](../../.claude/rules/external-contracts.md)와 모든 소비처를 확인한다.

### 8.1 연결 엔드포인트

| 구분 | 경로 | 용도 | 현재 사용처 |
|---|---|---|---|
| 기본 | `/ws-native` | native WebSocket transport | 프론트, 현행 k6 시나리오 |
| 선택 | `/ws-sockjs` | SockJS fallback | fallback 클라이언트, `k6/legacy` 시나리오 |

두 endpoint 모두 `websocket.yml`에 등록되어 있고 `setAllowedOriginPatterns("*")`를 적용한다. native endpoint를 기본으로 사용하며, SockJS endpoint는 호환성이 필요한 클라이언트를 위해 유지한다.

### 8.2 STOMP prefix

| prefix | 역할 | 서버 설정·사용 방식 |
|---|---|---|
| `/msg` | 클라이언트 → 서버 application destination | `@MessageMapping` 진입점 |
| `/user` | 사용자별 destination | `convertAndSendToUser` 또는 사용자 destination 직접 구성 |
| `/topic` | 방 등 다수 구독자 대상 | simple broker destination |
| `/queue` | 사용자별 단일 논리 목적지 | simple broker destination 또는 직접 전송 destination |

실제 클라이언트 구독 경로는 사용자 prefix를 포함한다. 예를 들어 ACK 구독은 `/user/queue/chat/ack`이고, 서버 내부의 공통 destination 상수는 `/queue/chat/ack`만 표현한다.

### 8.3 메시지 destination과 payload

destination 상수는 `common-core/StompDestination`에서 관리한다.

| 방향 | destination | payload 및 필드 |
|---|---|---|
| inbound | `/msg/chat.send` | `StompChatMessageSendRequest`: `clientMessageId`, `roomId`, `writerId`, `content` |
| outbound | `/topic/chat/{roomId}` | `StompChatMessageBatchPayload`: `roomId`, `messages[]`<br>각 메시지: `messageId`, `roomId`, `writerId`, `content`, `timestamp`, `clientMessageId` |
| outbound | `/user/queue/chat/ack` | `StompChatMessageAckPayload`: `id`, `clientMessageId`, `success`, `ts`, `errors`, `errorCode` |
| outbound | `/user/queue/chat/badge` | `StompMyChatRoomBadgePayload`: `roomId`, `lastMsgContent`, `lastMsgCreatedAt` |
| outbound | `/user/queue/notification` | `StompWebNotificationPayload`: `notificationId`, `type`, `title`, `body`, `createdAtMs`, `link`, `messageParts`, `data` |

알림 payload의 `messageParts`(`WebNotificationMessagePart`)와 `data`(`PriceAlertPayload`)는 `notification-contract` 타입을 그대로 쓴다. 프런트가 같은 형식을 읽도록 의도된 공유 타입이라 게이트웨이 타입으로 바꾸지 않는다. 알림 서비스가 이 타입을 바꾸면 STOMP 응답과 프런트 `src/types/notification.ts`를 함께 확인한다. 형식은 `WebNotificationStompWireCompatibilityUnitTest`가 고정한다.

실패 ACK(`success=false`)의 `errorCode`는 문자열이다.

| 발생 경로 | 코드 | 의미 |
|---|---|---|
| STOMP 입력 | `VALIDATION_ERROR`, `RATE_LIMIT_EXCEEDED`, `SERVER_ERROR` | 요청 검증 실패, 송신 제한, STOMP 처리 오류 |
| gRPC 저장 | `NOT_FOUND`, `INVALID_ARGUMENT`, `FAILED_PRECONDITION` | 대상 없음, 잘못된 요청, 처리 조건 불충족 |
| gRPC 저장 | `UNAVAILABLE` | 일시적으로 연결할 수 없음(서버 다운·연결 실패) |
| gRPC 저장 | `INTERNAL`, `RESOURCE_EXHAUSTED` | 서버 내부 오류, 서버 자원 고갈 |
| gRPC 저장 | `DEADLINE_EXCEEDED`, `CANCELLED` | 응답 시간 초과, 호출 취소. 시간 초과만 게이트웨이에서 보상 삭제 |
| gRPC 저장 | `UNKNOWN` | 매핑되지 않은 상태 또는 분류할 수 없는 오류 |

게이트웨이는 자동 재시도하지 않는다. 저장과 보상 삭제의 알려진 실패는 `ws.grpc.client.errors{target,method,code}`로 각각 기록한다. 보상 삭제 실패는 원래 저장 실패 ACK의 코드를 바꾸지 않는다.

채팅 브로드캐스트는 단건 payload가 아니라 `messages[]`를 가진 봉투로 전송한다. 배열 순서는 서버가 받은 순서이며, 이 STOMP wire payload는 내부 Kafka `ChatMessageBroadcastEvent`와 다른 외부 표현이다.

### 8.4 destination별 전달 경로

```text
채팅 송신
  client → /msg/chat.send
         → @MessageMapping
         → chat gRPC 저장
         → /topic/chat/{roomId} 브로드캐스트

ACK·뱃지
  서버 → LocalSessionCache에서 로컬 세션·목적지 구독 ID 조회
       → clientOutboundChannel 직접 제출
       → WebSocket 전송

웹 알림
  Kafka 이벤트 → convertAndSendToUser
               → /user/queue/notification
               → WebSocket 전송
```

ACK와 뱃지는 `brokerChannel`을 거치지 않는다. `DirectStompChatMessageAckAdapter`와 `DirectStompMyChatRoomBadgeAdapter`가 `LocalSessionCache`에서 세션별 구독 ID를 찾아 헤더에 넣고 `clientOutboundChannel`에 직접 제출한다. 이는 TCP 소켓에 직접 쓰는 것이 아니라 Spring의 outbound 전송 계층을 호출하는 방식이다.

- ACK: 세션 또는 ACK 구독을 찾지 못하거나 전송에 실패하면 `chat.message.ack.direct.failed`로 센다. ACK는 발신자에게 처리 결과를 알려야 하므로 폴백 없이 실패를 관측한다.
- 뱃지: 로컬 세션이 없으면 정상적인 대상 부재로 `chat.badge.direct.skipped`에 기록한다. 로컬 세션은 있지만 뱃지 구독 ID가 없거나 전송에 실패하면 `chat.badge.direct.failed`로 센다.
- 알림: `convertAndSendToUser` 경로를 사용하므로 ACK·뱃지의 직접 전송 경로와 다르다.

### 8.5 공통 전송 설정

- payload 변환은 `MappingJackson2MessageConverter`를 사용한다.
- broker·inbound·outbound는 각각 커스텀 `ThreadPoolTaskExecutor`를 사용한다.
- simple broker의 `broker cacheLimit`은 8192다.
- 세션별 직접 전송에 필요한 구독 ID는 `SessionSubscribeEvent`에서 등록하고 `UNSUBSCRIBE`·`DISCONNECT`에서 함께 제거한다. 구독 ID가 누락되면 클라이언트가 MESSAGE 프레임을 매칭하지 못해 조용히 전달되지 않는다.

## 9. 확인 필요 항목

미해결 확인/결정 항목은 [`../../TODO.md`](../../TODO.md)에서 통합 관리한다. websocket-gateway 관련 항목:

- 세션 위치 TTL은 `websocket.session.ttl`(기본 `3m`, `git-config-repo/dynamic/websocket-gateway.yml`)로 주입된다. 값 조정은 Config 변경만으로 가능하다.
- **TODO 1.5**(기존, oauth2-client) — WebSocket 핸드셰이크의 `?access_token=` 쿼리 토큰 전달과 `X-User-Id` 주입 경로. 핸드셰이크 인증 전제와 연결.
- **TODO 5.5** — 브로드캐스트 유실을 클라이언트가 감지·복구할 경로가 없다(§6 best-effort 절). 순번 추가는 STOMP wire payload 변경(외부 계약).

## 10. 테스트 현황

| 영역 | 테스트 | 검증 범위·비고 |
|---|---|---|
| application | `ChatMessageSendServiceUnitTest`, `LocalSessionCacheUnitTest` | 메시지 송신, 세션·ACK·뱃지 구독 ID, unsubscribe·세션 제거 시 동반 삭제 |
| adapter-in | `StompControllerUnitTest`, `StompChatMessageExceptionHandlerUnitTest`, `ExecutorConfigUnitTest`, `ExecutorConfigRejectionKindUnitTest`, `RedisChatMessageRateLimiter*Test`, `KafkaWebsocketGatewayBinderUnitTest`, `WebNotificationStompWireCompatibilityUnitTest` | STOMP 입력·실패 ACK의 `clientMessageId`, executor 설정·거절 태스크 목적지 분류, rate limit, Kafka 이벤트 → command 변환, 알림 Kafka 이벤트 → STOMP JSON 형식 고정 |
| adapter-out | `BatchingChatMessageBroadcastAdapterUnitTest`, `CoalescingMyChatRoomBadgeAdapterUnitTest`, `DirectStompMyChatRoomBadgeAdapterUnitTest`, `DirectStompChatMessageAckAdapterUnitTest`, `GrpcChatMessageCommandAdapterUnitTest`, `RedisSessionLocationAdapterUnitTest` | 브로드캐스트 순서·상한, 뱃지 conflation·flush, 직접 전송 헤더·세션·구독 부재·다중 세션, gRPC·Redis 세션 위치 |
| bootstrap | `BootSmokeTest` | 실제 `git-config-repo` 설정을 import. 설정 키 누락은 부팅 실패로 검출 |
| 부하 | [`chat/load-test-results/.../README.md`](../../chat/load-test-results/chatmessage/websocket-gateway/README.md) | 동일 조건 3회 부하에서 유실 0·ACK 실패 0 및 병목 검증. 16GB 공유 호스트의 p90은 목표치·확정 용량으로 해석하지 않음 |

## 11. 컴파일 · 테스트 · CI 명령

- 컴파일: `./gradlew :websocket-gateway:websocket-gateway-application:compileKotlin` 등 서브모듈 단위.
- 서브모듈 테스트: `./gradlew :websocket-gateway:websocket-gateway-application:test`, `:websocket-gateway:websocket-gateway-adapter-out:test`.
- 서비스 CI: `./gradlew websocketGatewayCi`(빌드+테스트+ArchUnit 포함).
- 전체 build/test, `bootRun`, 실행, 배포는 명시적 요청 없이 수행하지 않는다.

## 12. 변경 위험도가 높은 파일

| 파일 | 이유 |
|---|---|
| `common-core/StompDestination` · `StompConfig` | STOMP destination/endpoint/prefix 계약(프론트·k6) |
| `StompChatMessageBatchPayload`/`StompChatMessagePayload`/`*AckPayload`/`*BadgePayload`/`*WebNotificationPayload` | wire payload 계약 |
| `BatchingChatMessageBroadcastAdapter` · `CoalescingMyChatRoomBadgeAdapter` | 배칭·conflation 창과 버퍼. 프레임 수와 지연을 동시에 정한다 |
| `DirectStompChatMessageAckAdapter` | ACK 가 브로커를 우회한다. 헤더(세션·구독 ID)가 틀리면 **조용히 전달되지 않는다** |
| `DirectStompMyChatRoomBadgeAdapter` | 뱃지가 브로커를 우회한다. 뱃지 구독 ID 수명과 직접 전송 실패 지표를 함께 유지해야 한다 |
| `KafkaWebsocketGatewayBinder` · `websocket-gateway.yml` stream | 소비 토픽·group(per-instance)·concurrency |
| `GrpcChatMessageCommandAdapter` | `chatmessage.v1` 소비(저장·hardDelete 보상) |
| `LocalSessionCache`/`RedisSessionLocationAdapter`/`WebSocketSessionEventHandler` | 세션 위치·push 라우팅 정합성. **ACK·뱃지 구독 ID 도 여기 있다** — 구독·세션 제거 경로가 늘면 함께 지워야 한다 |

## 13. 관련 문서와 rules

- 상류(메시지 저장·브로드캐스트 발행): [`CHAT.md`](CHAT.md)(`chatmessage.v1`, broadcast 이벤트), [`NOTIFICATION.md`](NOTIFICATION.md)(`web-notification-broadcast-event`)
- 루트 흐름: [`../SERVICE_FLOWS.md`](../SERVICE_FLOWS.md)(§8 채팅 송신), wire payload [`../ARCHITECTURE.md §7.4`](../ARCHITECTURE.md)
- 인증·헤더 전파: [`API_GATEWAY.md`](API_GATEWAY.md)
- 계약/보안/아키텍처/테스트 rules: `../../.claude/rules/{external-contracts,security,architecture,testing}.md`
