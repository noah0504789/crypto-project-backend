# ARCHITECTURE

이 문서는 `crypto-project-backend`의 전체 시스템 구조와 모듈 관계를 사람이 읽기 위한 설명 문서다.
모든 내용은 현재 브랜치의 실제 코드·설정을 근거로 하며, 각 항목에 관련 클래스·설정 파일을 함께 표기한다.
문서와 코드가 어긋나면 **코드가 기준**이다. 코드만으로 의도를 알 수 없는 항목은 판정하지 않고 [`../TODO.md`](../TODO.md)에서 관리한다.

---

## 1. 개요

- 언어/런타임: Java 17. `outbox-poller`, `market-detection`(`-application`·`-adapter-in`), `spring-cloud-config`·`upbit-connector`·`user`·`oauth2-client`·`oauth2-authorization-server`·`websocket-gateway`(`-bootstrap` 제외), `market`·`notification`·`chat`(`-bootstrap`·`-contract` 제외), `spring-cloud-api-gateway` 본 코드는 코틀린 1.9
- 프레임워크: Spring Boot **3.4.0**, Spring Cloud **2024.0.2** (`gradle/libs.versions.toml`)
- 빌드: Gradle 멀티프로젝트 + `build-logic` precompiled convention plugin (별도 included build, `settings.gradle:2`)
- 아키텍처: 헥사고날(포트/어댑터) 멀티모듈
- 인프라: Eureka(서비스 디스커버리), Spring Cloud Config(git + Vault), gRPC(net.devh), Kafka(Spring Cloud Stream / Kafka Streams), MySQL, MongoDB, Redis Cluster + Redisson
- 주요 라이브러리 버전: gRPC 1.64.0 / protobuf 3.25.3 / grpc-spring 3.1.0.RELEASE / Kafka 3.8.0 / Redisson 3.40.0 / Spring Vault 4.0.2 / OkHttp 4.12.0 / Caffeine 3.1.8 / ArchUnit 1.4.2 / Testcontainers 1.21.0 (`gradle/libs.versions.toml`)

발견된 Gradle 프로젝트: 루트 포함 **88개**(root + 87 subproject, `./gradlew projects` 실측). 실행 가능한 Spring Boot 애플리케이션은 **13개**다.

---

## 2. 시스템 구성

13개 실행 서비스와 인프라 구성 요소는 다음과 같다.

```mermaid
graph TB
  FE(("Frontend / Client"))
  GW["spring-cloud-api-gateway<br/>JWT Resource Server · 라우팅 · CORS · X-User-Id 전파"]

  subgraph SYNC["동기 경로"]
    OC["oauth2-client"]
    US["user"]
    CH["chat"]
    WG["websocket-gateway"]
    ETC["기타 REST"]
    AS["oauth2-authorization-server"]
  end

  subgraph ASYNC["비동기 경로 (Kafka)"]
    UPC["upbit-connector"]
    MD["market-detection"]
    NOTI["notification"]
    WG2["websocket-gateway"]
    OBP["outbox-poller"]
    SVCS["각 서비스 Outbox"]
    CONS["소비 서비스"]
  end

  subgraph INFRA["인프라"]
    EUR["spring-cloud-eureka-server<br/>디스커버리"]
    CFG["spring-cloud-config<br/>Config + Vault"]
  end

  MYSQL[("MySQL<br/>user · market · outbox")]
  MONGO[("MongoDB<br/>chat · notification")]
  REDIS[("Redis Cluster<br/>auth · chat · session")]

  FE -->|"REST · WebSocket(STOMP)"| GW
  GW --> OC
  GW --> US
  GW --> CH
  GW --> WG
  GW --> ETC
  OC -->|"gRPC auth.v1"| AS
  AS -->|"gRPC user.v1"| US
  WG -->|"gRPC → chat"| CH
  GW -->|"gRPC auth.v1"| AS

  UPC -->|"upbit-ticker-event"| MD
  MD -->|"price-alert-detected-event"| NOTI
  NOTI -->|"web-notification-broadcast-event"| WG2
  SVCS --> OBP -->|"Kafka"| CONS

  US --- MYSQL
  CH --- MONGO
  NOTI --- MONGO
  AS --- REDIS
  CH --- REDIS
  WG --- REDIS
```

서비스별 상세 역할은 §4를, 흐름은 `docs/SERVICE_FLOWS.md`를 참고한다.

---

## 3. 모듈 구조와 계층

### 3.1 도메인 서비스의 모듈 분리

각 도메인 서비스는 헥사고날 계층을 Gradle 서브모듈로 분리한다(`settings.gradle`).

| 서브모듈 | 역할 |
|---|---|
| `*-domain` | Entity/Aggregate/VO/Enum/정책. 프레임워크 비의존(코어만) |
| `*-application` | UseCase(포트 in), 포트 out, Command/Query 서비스, 트랜잭션 경계 |
| `*-adapter-in` | REST Controller, gRPC Service, STOMP Controller, Kafka Consumer 바인더 |
| `*-adapter-out` | JPA/Mongo/Redis/Kafka/gRPC Client 등 아웃바운드 어댑터 |
| `*-client` | 다른 서비스가 소비하는 gRPC 클라이언트 래퍼 |
| `*-contract` | 외부 공유 DTO·이벤트 계약 |
| `*-bootstrap` | 실행 모듈. 계층 조립 + Spring Boot Application |

서비스별 존재 계층은 일정하지 않다. 예: `market-detection`은 `-bootstrap`/`-contract`만 있는 축소형이다(§4).

### 3.2 의존 방향

표본 `build.gradle`로 확인한 실제 의존 방향(안쪽 domain을 향함):

- 채팅·알림 방송 계약은 record로 정의하고 생산 애플리케이션에서 OutboxEnvelope에 라우팅 정보를 담는다.
- `*-domain` → `common:common-core`만 (프레임워크 비의존, `chat/chat-domain/build.gradle`)
- `*-application` → `*-domain`(`api`) + `*-contract` + 인프라 common + 영속/Kafka 라이브러리 (`chat/chat-application/build.gradle`)
- `*-adapter-out` → `*-application`(도메인은 전이 노출) (`chat/chat-adapter-out/build.gradle`)
- `*-bootstrap` → domain + application + adapter-in + adapter-out + actuator/cloud client (`chat/chat-bootstrap/build.gradle`)

### 3.3 build-logic convention plugin

`build-logic/src/main/groovy/`의 precompiled plugin 6종:

- `crypto-common-library.gradle`: 기반. `java-library` + `io.spring.dependency-management`, Boot/Cloud BOM, Lombok, `spring-boot-starter-test`, Java 17, `-parameters`
- `crypto-domain.gradle` / `crypto-application.gradle` / `crypto-adapter.gradle`: **현재는 `crypto-common-library`만 적용하는 의미상 별칭**(내용 동일)
- `crypto-bootstrap.gradle`: 실행 모듈. `org.springframework.boot` 적용, `bootJar` 활성/`jar` 비활성, `buildInfo()`, `bootRun`
- `crypto-kotlin.gradle`: 코틀린 모듈이 위 plugin 과 함께 적용한다. Kotlin JVM(대상 17), Spring 빈 상속 허용(`plugin.spring`), `kotlin-reflect`
- `crypto-kotlin-jpa.gradle`: JPA 엔티티가 있는 코틀린 모듈이 `crypto-kotlin` 대신 적용한다. 엔티티에 인자 없는 생성자를 만들고 상속을 허용한다
- `crypto-quality.gradle`: Java·Kotlin·Gradle 포맷 검사와 `check`의 `spotlessCheck` 연결

계층 강제는 plugin이 아니라 각 모듈의 `project(...)` 의존으로 이루어진다. 아키텍처 규칙 위반은 `common:common-arch-test`(ArchUnit)가 모든 서비스 CI에서 검증한다(§10). 실제 자동 규칙의 범위와 한계는 [`harness/ARCHITECTURE_CONSTRAINTS.md`](harness/ARCHITECTURE_CONSTRAINTS.md)를 따른다.

---

## 4. 서비스 카탈로그

실행 애플리케이션 13개. 클래스는 모두 `org.example.*.Main`(`@SpringBootApplication`). **서버 port는 로컬 yml이 아니라 원격 Config(`git-config-repo`)에서 주입되므로 로컬 코드만으로는 확인 불가**이며, 예외로 `spring-cloud-config`만 `server.port: 8888`을 로컬에 명시한다.

| 서비스 | 실행 모듈 | app name | 저장소/외부 | gRPC 서버 | gRPC 클라이언트 소비 |
|---|---|---|---|---|---|
| user | user-bootstrap | user-service | MySQL | `user.v1` | — |
| oauth2-authorization-server | …-bootstrap | oauth2-authorization-server | Redis, Vault Transit | `auth.v1` | `user.v1` |
| oauth2-client | oauth2-client-bootstrap | oauth2-client | 외부 OAuth(Google/Kakao) | — | `auth.v1`, `user.v1` |
| spring-cloud-api-gateway | (단일) | api-gateway | — | — | `auth.v1` |
| chat | chat-bootstrap | chat-service | MongoDB, Redis | `chatmessage.v1` | — |
| websocket-gateway | …-bootstrap | websocket-gateway | Redis | — | `chatmessage.v1` |
| market | market-bootstrap | market-service | MySQL | `market.v1` | — |
| market-detection | …-bootstrap | market-detection | — (Kafka Streams 상태만) | — | — |
| notification | notification-bootstrap | notification-service | MongoDB | — | `market.v1` |
| outbox-poller | (단일) | outbox-poller | MySQL, Kafka | — | — |
| spring-cloud-config | …-bootstrap | (config server) | git, Vault | — | — |
| spring-cloud-eureka-server | (단일) | eureka-server | — | — | — |
| upbit-connector | …-bootstrap | upbit-connector | Upbit WebSocket | — | `market.v1` |

특이 애노테이션: chat/outbox-poller `@EnableScheduling`, spring-cloud-config `@EnableConfigServer`, eureka-server `@EnableEurekaServer`.

### 서비스별 역할 요약

- **user**: 로컬 회원가입/OAuth2 가입, 프로필 조회·수정, 권한. REST base `/user`(컨텍스트 `/api/v1`), gRPC `user.v1`. (`UserController`, `GrpcUserService`) — **상세: `docs/modules/USER.md`**
- **oauth2-authorization-server**: 내부 OAuth2 Authorization Server. `TOKEN_EXCHANGE` + `REFRESH_TOKEN` 그랜트, Vault Transit RS256 서명, Redis 토큰 저장, gRPC `auth.v1`. (`oauth2-authorization-server-adapter-in/.../config/`, `-adapter-out/.../token/adapter/out/`) — **상세: `docs/modules/OAUTH2_AUTHORIZATION_SERVER.md`**
- **oauth2-client**: 외부 OIDC 로그인(Google/Kakao) → 내부 AS token-exchange, refresh/logout, `OAuth2AuthorizedClient`(Redis) 관리. (`oauth2-client-adapter-in/.../config/`, `-application/.../authorizedclient/`) — **상세: `docs/modules/OAUTH2_CLIENT.md`**
- **spring-cloud-api-gateway**: Reactive Gateway + JWT Resource Server. 라우팅·CORS·`X-User-Id` 전파·blacklist 검증·Redis token bucket 기반 HTTP/WebSocket handshake 속도 제한. (`ReactiveRouteConfig`, `RateLimitConfig`, `ReactiveJwtDecoderConfig.java`, `CorsConfig.java`)
- **chat**: 채팅방/메시지. MongoDB + Redis 캐시, gRPC `chatmessage.v1`, Outbox → Kafka, DLQ 소비. 쓰기는 캐시-우선 + Outbox, 영속은 Kafka consumer가 비동기 수행. (`chat/chat-adapter-in`, `MongoChatMessageAdapter`) — **상세: `docs/modules/CHAT.md`**
- **websocket-gateway**: STOMP 게이트웨이. `chatmessage.v1` gRPC 클라이언트, Kafka broadcast consumer(인스턴스별 group) → 로컬 세션 보유자에게 STOMP push, 세션 위치 로컬+Redis(`{session}`). (`websocket-gateway/.../adapter/in/websocket/`, `KafkaWebsocketGatewayBinder`) — **상세: `docs/modules/WEBSOCKET_GATEWAY.md`**
- **market**: 마켓 카탈로그·가격알림 설정. MySQL, gRPC `market.v1`(MarketService, PriceAlertSettingService), Caffeine 캐시 + `market-broadcast-event`로 인스턴스별 캐시 무효화. (`market/market-adapter-in/.../grpc/`) — **상세: `docs/modules/MARKET.md`**
- **market-detection**: `upbit-ticker-event`를 소비해 Kafka Streams로 변동률을 탐지하고 `PriceAlertDetectedEvent`를 발행한다. 수집은 `upbit-connector` 소관이다. (`PriceChange`, `PriceAlertDetectionProcessor`) — **상세: `docs/modules/MARKET_DETECTION.md`**
- **notification**: 알림 생성·저장·전달. Kafka consumer(`price-alert-detected-event`), MongoDB, `market.v1`(수신자 조회) gRPC 클라이언트, Outbox → `web-notification-broadcast-event`. (`KafkaNotificationBinder`, `PriceAlertRecipientQueryAdapter`) — **상세: `docs/modules/NOTIFICATION.md`**
- **outbox-poller**: 모든 서비스의 Outbox/DLQ 레코드를 폴링 → Kafka 발행. `EventPublisherPort` 빈 보유 유일 서비스, dispatchType별(GENERAL/BROADCAST) 분리 폴링. (`OutboxEventScheduler`, `KafkaEventPublisher`) — **상세: `docs/modules/OUTBOX_POLLER.md`**
- **spring-cloud-config**: Config Server(git + Vault), JWKS 엔드포인트, Vault Transit 서명 대행. (`JwksController`, `-adapter-out/.../vault/`) — **상세: `docs/modules/SPRING_CLOUD_CONFIG.md`**
- **spring-cloud-eureka-server**: 서비스 디스커버리(HTTP `lb://` + gRPC metadata 기반). (`spring-cloud-eureka-server/.../Main.java`, `git-config-repo/infrastructure/eureka-{server,client}.yml`) — **상세: `docs/modules/EUREKA_SERVER.md`**
- **upbit-connector**: Upbit 외부 API 통신 전담 WebFlux 서비스. Reactor Netty로 실시간 시세를 수집해 종목별 스로틀을 적용하고 `upbit-ticker-event`로 발행한다(market-detection 소비). (`UpbitWebsocketTickerStreamAdapter`, `UpbitTickerCollectService`) — **상세: `docs/modules/UPBIT_CONNECTOR.md`**

---

## 5. 공통 모듈(common-*)

`common`(부모)은 17개 common-* 모듈을 `api`로 재수출하는 파사드다(`common/build.gradle`, `common-test`·`common-arch-test`·`common-actuator-*`는 제외). — **상세: `docs/modules/COMMON.md`**

| 모듈 | 역할 | 주요 산출물 |
|---|---|---|
| common-core | 계약 enum·properties | `RedisKey`, `KafkaTopic`, `KafkaHeaderKey`, `StompDestination`, `JwtClaimKey`, `ApiPathProperties`, `JwtProperties` |
| common-exception | 공통 예외 계층(외부 의존 0) | `InfrastructureException`/`InvalidRequestException`/`ResourceNotFoundException`/`ForbiddenException`, `ErrorResponse` |
| common-validation | Bean Validation 공통 | `ValidationResult`, `FieldErrorDetail`, `NotBlankIfPresent`, 메시지 번들 |
| common-time | 시각 조회·존 변환·경과시간 측정 | `Clock`(주입 인터페이스)/`ClockService`(`monotonicTimeNanos` 포함), `ServiceTimeConverter`(`ZONE_ID=Asia/Seoul`) |
| common-jpa | JPA + Read Replica 라우팅 | `ReadReplica`, `ReadReplicaAspect`, `DataSourceContextHolder`, `ReplicationRoutingDataSource`, `BaseEntity` |
| common-event | 이벤트 계약/메시지 생성 | `KafkaEvent`, `KafkaEventFactory`, `HandleableEvent`, `RecoverableEvent` |
| common-inbox-core / common-inbox-jpa | Consumer Inbox 멱등 처리 | `InboxEventHeaders`, `Inbox`, `InboxRecordPort` / `JpaInboxRecordAdapter`, `InboxException` |
| common-tx | 트랜잭션 커밋 후 실행 | `AfterCommitExecutor` |
| common-web | REST 예외 처리 | `GlobalExceptionHandler`(`@RestControllerAdvice`) |
| common-grpc-server | gRPC 서버 예외 처리 | `AbstractGrpcExceptionAdvice` |
| common-grpc-client | gRPC client 비동기 연결·오류 처리 | `GrpcFutures`, `GrpcExceptionTranslator`, `GrpcClientException`, `GrpcFailureCode` |
| common-outbox-core / common-outbox-jpa | Outbox/DLQ 도메인·서비스 | `Outbox`, `Dlq`, `JpaOutboxAdapter`, `OutboxEventListListener` |
| common-redis | Redis 코덱·Fail-open | `RedisValueCodec`, `RedisHashCodec`, `CacheFailOpen(Aspect)` |
| common-redisson | 분산락 | `DistributedLockExecutor`, `RedissonConfig` |
| common-id | Snowflake ID 생성 | (직접 열람 안 함, `idgen.yml`/user에서 사용) |
| common-mongo | Mongo 설정·일시 장애 판정 | `MongoTransientFailures` (chat/notification/outbox-mongo 사용) |
| common-retry | 재시도·소비 에러 처리 | `RetryConfig`, `nonSkippingConsumerErrorHandler` (chat 사용) |
| common-test | 테스트 픽스처 | testcontainers/embedded mysql·redis·mongo (직접 열람 안 함) |
| common-arch-test | ArchUnit 규칙 | 모든 서비스 CI 게이트 (규칙 내용 직접 열람 안 함) |
| common-actuator-core/webmvc/webflux | 모니터링 공통 | (직접 열람 안 함) |
| common-util | 기술 무관 유틸리티 | `EventIdUtils`, `SingleFlight` |

---

## 6. 데이터 저장소

- **MySQL**: user, market, outbox-poller. `spring.sql.init`로 `classpath:sql/schema.sql` 초기화. 스키마 힌트:
  - `user`: PK `id`(Snowflake), `public_id` UUID unique(updatable=false), `email` not null. `user_role`: PK `(user_id, role)`, `granted_at`, `role` CHECK(`USER`·`ADMIN`). (`JpaUser`, `JpaUserRole`)
  - `market`: unique `uk_markets_market_code`. (`JpaMarket`)
  - `price_alert_setting`: 복합 unique `(user_public_id, market_id)` + index `(market_id)`. (`JpaPriceAlertSetting`)
- **MongoDB**: chat, notification.
  - `chat_room`: CompoundIndex `{category, popularity, _id}` partial `{deleted:false}`, `title` unique partial. (`MongoChatRoom`)
  - `chat_message`, `chat_room_membership`, `notification`, `notification_recipient`.
- **Redis Cluster**: 6노드 구성(`git-config-repo/infrastructure/redis.yml`). 키는 `common-core/RedisKey` enum으로 중앙 관리. Cluster Hash Tag로 슬롯 고정: `{chat}`, `{auth}`, `{session}`, `{noti}`.
- **Read Replica 라우팅**: `common-jpa`에 라우팅 DataSource가 구현되어 있고, 이를 실제로 배선한 서비스는 **market 하나**다(`market/market-adapter-out/.../infra/config/DatasourceConfig.java`: write/read Hikari + `ReplicationRoutingDataSource` + `LazyConnectionDataSourceProxy`, 상세는 `docs/modules/MARKET.md §10`). **user는 `spring.datasource.write` 단일 Hikari만 구성**하며 read pool도 라우팅 DataSource도 두지 않는다(`user/user-adapter-out/.../infra/config/DataSourceConfig.java`, 상세는 `docs/modules/USER.md §10`). 라우팅 트리거는 `@ReadReplica`+Aspect이며 `@Transactional(readOnly=true)`만으로는 read로 가지 않는다(§8.6).

---

## 7. 서비스 간 통신

### 7.1 gRPC (net.devh, `discovery:///` 주소)

proto 4개(`protobuf/src/main/proto/**`)와 서버/클라이언트 매핑:

| proto | 서버 구현 모듈 | 클라이언트 소비 모듈 |
|---|---|---|
| `market.v1`(MarketService.GetEnabledMarkets, PriceAlertSettingService.FindReceiverIds) | market-adapter-in | notification-adapter-out, upbit-connector, market 자체 |
| `chatmessage.v1`(save, HardDelete) | chat-adapter-in | websocket-gateway-adapter-out |
| `user.v1`(FindByEmail, SignUpOauth2) | user-adapter-in | oauth2-authorization-server, oauth2-client |
| `auth.v1`(Access/Refresh/Blacklist/AuthorizedClient) | oauth2-authorization-server-adapter-in | spring-cloud-api-gateway, oauth2-client |

클라이언트 deadline은 `*-client` 모듈의 `Grpc*ClientProperties`(prefix `app.grpc.<client-name>.deadline`)로 주입된다. 기본값은 chat-client `10s`, 나머지 `3500ms`이며 소비 서비스 yml에서 조정한다. 공용 client는 Reactor에 의존하지 않는 `CompletableFuture<GrpcResponse>`를 제공하고, DTO 매핑과 WebFlux의 `Mono` 변환은 소비 adapter가 담당한다([상세 명세](GRPC_CLIENTS.md)). 예외는 REST가 아닌 `AbstractGrpcExceptionAdvice` + 서비스별 `@GrpcAdvice`로 처리.

### 7.2 Kafka (Spring Cloud Stream / Streams)

- 공통 설정: `git-config-repo/infrastructure/kafka.yml`(멱등 producer acks=all, JsonDeserializer, isolation read_committed).
- 이벤트 헤더 계약(`common-core/KafkaHeaderKey`): `transaction_id`, `__TypeId__`, `dlq_id`, `KafkaHeaders.KEY`(partition key). `__TypeId__`는 클래스 이름이 아니라 논리 이름(`common-core/KafkaMessageType`)이다. 소비자는 서비스별 `spring.json.type.mapping`으로 논리 이름을 클래스에 매핑하고, 기존 FQCN 헤더도 읽는다. 소비자 매핑을 먼저 배포하고 생산자를 전환한다. 기존 Outbox·DLQ 및 토픽 레코드 소진 후 trusted packages 범위를 검토한다.

| 논리 타입 헤더 | 수신 이벤트 |
|---|---|
| `chat.message.broadcast.v1` | `ChatMessageBroadcastEvent` |
| `chat.message.cache.refill.dlq.v1` | `ChatMessageCacheRefillDlqEvent` |
| `chat.message.cache.refill.v1` | `ChatMessageCacheRefillEvent` |
| `chat.message.persist.dlq.v1` | `ChatMessagePersistDlqEvent` |
| `chat.message.persist.v1` | `ChatMessagePersistEvent` |
| `chat.room.active.dlq.v1` | `ChatRoomActiveDlqEvent` |
| `chat.room.active.v1` | `ChatRoomActiveEvent` |
| `chat.room.badge.broadcast.v1` | `MyChatRoomBadgeBroadcastEvent` |
| `chat.room.member-activity-cache.invalidate.dlq.v1` | `ChatRoomMemberActivityCacheInvalidateDlqEvent` |
| `chat.room.member-activity-cache.invalidate.v1` | `ChatRoomMemberActivityCacheInvalidateEvent` |
| `chat.room.cache.delete.dlq.v1` | `ChatRoomCacheDeleteDlqEvent` |
| `chat.room.cache.delete.v1` | `ChatRoomCacheDeleteEvent` |
| `chat.room.info-cache.invalidate.dlq.v1` | `ChatRoomInfoCacheInvalidateDlqEvent` |
| `chat.room.info-cache.invalidate.v1` | `ChatRoomInfoCacheInvalidateEvent` |
| `market.catalog.changed.broadcast.v1` | `MarketCatalogChangedBroadcastEvent` |
| `notification.save.dlq.v1` | `NotificationSaveDlqEvent` |
| `notification.save.v1` | `NotificationSaveEvent` |
| `notification.web.broadcast.v1` | `WebNotificationBroadcastEvent` |
| `price.alert.detected.v1` | `PriceAlertDetectedEvent` |
| `upbit.ticker.v1` | `UpbitTickerEvent` |

- 토픽 카탈로그(`common-core/KafkaTopic`): `chatroom-event(.dlq)`, `chatroom-broadcast-event`, `chatmessage-event(.dlq)`, `chatmessage-cache-event`(DLQ 는 `chatmessage-event.dlq`), `chatmessage-broadcast-event`, `notification-event(.dlq)`, `web-notification-broadcast-event`, `market-broadcast-event`, `price-alert-detected-event`. `upbit-ticker-event`는 `upbit-connector`가 발행하고 market-detection Kafka Streams가 소비한다.
- Kafka Streams: `market-detection`의 `KafkaMarketDetectionBinder` + `PriceAlertDetectionProcessor`가 WindowStore `upbit-ticker-store`를 다루고, 계산은 `-application`의 `PriceChange`가 담당한다.

### 7.3 REST

게이트웨이가 외부 경로를 rewrite하여 하위 서비스의 `/api/v1/...`로 전달. 컨트롤러: `UserController`, `ChatRoomController`/`ChatMessageController`, `MarketController`/`PriceAlertSettingController`, `NotificationController`, `AuthController`(oauth2-client), `DlqPollerController`(outbox-poller), `JwksController`(config). 예외 응답은 `ErrorResponse`/`ValidationResult`(common-core).

### 7.4 WebSocket / STOMP

`StompConfig`:
- 기본 엔드포인트는 native WebSocket `/ws-native`다. 프론트와 현행 부하테스트가 이 경로를 사용하며, SockJS `/ws-sockjs`는 선택 옵션으로 등록만 유지한다. 브로커 `/topic`·`/queue`, appPrefix `/msg`, userPrefix `/user`.
- 핸드셰이크에서 `X-User-Id`(게이트웨이 주입)로 STOMP Principal 결정.
- Destination 계약(`common-core/StompDestination`): `/topic/chat/`(prefix), `/queue/chat/badge`, `/queue/chat/ack`, `/queue/notification`. 인바운드 `@MessageMapping("/chat.send")`.
- 아웃바운드 wire payload(클라이언트가 실제 수신하는 형태, 계약):
  - `/topic/chat/{roomId}` 방 브로드캐스트 → **봉투** `StompChatMessageBatchPayload` `{ roomId, messages[] }`, 각 원소는 `StompChatMessagePayload` `{ messageId, roomId, writerId, content, timestamp(epoch millis, long), clientMessageId }`. 방 단위 100ms 시간창으로 묶어 보내며 **배칭이 꺼져 있어도 1건짜리 봉투로 나간다**(wire 형식 불변). 근거 `BatchingChatMessageBroadcastAdapter`/`StompChatMessageBroadcastAdapter` + `StompChatMessageBatchPayload`. 주의: 내부 Kafka 이벤트 `contract/chatmessage/ChatMessageBroadcastEvent{ payload, clientMessageId }`와 **다르다** — gateway가 `KafkaWebsocketGatewayBinder`의 변환 메서드로 flat 변환 후 전송한다. 로컬 전달 여부는 gateway가 자기 구독 레지스트리(`LocalSessionCache.hasLocalSubscriber(roomId)`)로 판정하므로 이벤트가 멤버 목록을 싣지 않는다. `createdAt(Instant)`는 `timestamp(epochMilli)`로 변환(null이면 `0`).
  - 채팅 ACK → `/user/queue/chat/ack`. 실패 여부는 `success`, 실패 사유는 문자열 `errorCode`로 전달한다. 전체 코드 목록은 [WebSocket Gateway 문서 §8.3](modules/WEBSOCKET_GATEWAY.md#83-메시지-destination과-payload)을 참고한다.
  - 알림 → `convertAndSendToUser(receiverId, "/queue/notification", payload)`로 **사용자별** 전송, 클라이언트 구독 destination은 **`/user/queue/notification`**(user-destination). payload `StompWebNotificationPayload` `{ notificationId, type, title, body, createdAtMs(epoch millis, long), link, messageParts, data(PriceAlertPayload) }`. `notificationId`는 REST 읽음 처리와 STOMP 중복 제거에 쓴다. 근거 `StompWebNotificationAdapter` + `StompWebNotificationPayload`. 흐름: Kafka `web-notification-broadcast-event` consume(`KafkaWebsocketGatewayBinder`) → command → 위 전송. 로컬 세션 있는 대상에게만 push.

---

## 8. 공통 아키텍처 패턴

### 8.1 Port & Adapter
`application/port/in`(UseCase)·`port/out`(Persistence/Cache) 인터페이스를 `adapter/out`에서 구현. 예: `UserPersistencePort` ↔ `JpaUserAdapter`.

### 8.2 Command / Query 분리
`*CommandService`/`*QueryService`(+ `*CommandUseCase`/`*QueryUseCase`)로 분리. user/chat/market/notification 전 서비스 적용.

### 8.3 트랜잭션 경계
애플리케이션 서비스는 저장소 경계에 맞는 named 트랜잭션 매니저를 사용한다. chat의 Mongo write는 `@Transactional("chatMongoTransactionManager")`를 사용한다. 발행 기록의 트랜잭션은 서비스가 연다(발행 포트·어댑터는 열지 않는다). `ChatMessageCommandService.save`는 `@Transactional("chatMongoTransactionManager")`로 이벤트 목록을 한 트랜잭션에 커밋하고(트랜잭셔널 아웃박스), `ChatRoomCommandService`는 방 쓰기가 이미 커밋됐거나(create 의 afterCommit) 트랜잭션 밖이라 활동 이벤트·캐시 보정 이벤트를 REQUIRES_NEW `TransactionTemplate` 빈(`chatMongoRequiresNewTransactionTemplate`, `MongoConfig`)으로 새로 커밋한다 — 끝난 트랜잭션에 합류하면 기록이 커밋되지 않기 때문이다. `MongoOutboxAdapter`는 세션 트랜잭션이 진행 중이 아니면 기록을 거부한다.

### 8.4 Domain Event → Outbox
chat은 `OutboxEventListPublishPort`를 통해 MongoDB에 이벤트를 기록하고, 메시지와 방 집계는 Kafka 이벤트를 받아 나중에 저장한다. DLQ는 같은 컬렉션에서 `dispatch=DLQ`로 구분한다.

JPA 서비스는 Spring `ApplicationEventPublisher`를 직접 쓰지 않고 `OutboxEventListPublishPort.publish(list)` → `SpringOutboxEventListPublishAdapter`(주입된 publisher) → `@EventListener OutboxEventListListener` → `JpaOutboxAdapter.saveAll`로 Outbox 테이블에 기록(`common-outbox`). 이벤트는 `AbstractOutboxEvent`/`AbstractOutboxEventList` 상속.

### 8.5 Outbox / DLQ
- `Outbox`(`Outbox`): 도메인 메서드 `markPublished()`, `markFailed()`, `increaseRetryCnt()`, `isRetryExhausted(int)`. `getDestination()`이 `aggregateType`(=Kafka topic) 반환.
- `Dlq`(`Dlq`): `markPublished()`, `markPublishFailed()`, `markCompleted()`, `markFailed(String)`. 상태 enum `DlqStatus`.
- `outbox-poller`가 `@Scheduled`로 general/broadcast/dlq를 분리 폴링 → `KafkaEventPublisher`(StreamBridge)로 발행. DLQ 폴러 on/off는 `DlqPollerController`.

### 8.6 Read Replica 라우팅
`@ReadReplica` + `ReadReplicaAspect`(이미 write 트랜잭션이 활성이면 라우팅하지 않음) + `DataSourceContextHolder`(ThreadLocal 중첩 카운팅) + `ReplicationRoutingDataSource`. `@Transactional(readOnly=true)`만으로는 라우팅되지 않는다. 실제 `@ReadReplica` 적용 지점은 `market/.../MarketQueryService.getMarkets()` 1곳이다(§6).

### 8.7 Redis Key 관리
`common-core/RedisKey` enum이 `pattern` + `expectedArgCount`를 보유하고 `keyFor(...)`가 인자 개수를 검증. Hash Tag `{chat}`/`{auth}`/`{session}`/`{noti}`로 클러스터 슬롯 고정. 캐시 조회 실패는 `CacheFailOpen`으로 fail-open 처리 가능.

### 8.8 예외 처리
- REST: `common-web/GlobalExceptionHandler`(`@RestControllerAdvice`) — 검증 실패→400, ResourceNotFound→204, InvalidRequest→404, Conflict→409, ServiceUnavailable→503, Infrastructure→500 등.
- gRPC: `common-grpc-server/AbstractGrpcExceptionAdvice`(`@GrpcExceptionHandler`) — 도메인 예외를 gRPC Status로 매핑. 서비스별 `@GrpcAdvice` 하위 클래스.

---

## 9. 구성·설정 관리

- 런타임 서비스는 로컬에 `application-*.yml` 프로파일 파일을 두지 않고, `spring-cloud-config`(`configserver:http://crypto-spring-cloud-config:8888`)에서 프로파일을 조합해 받는다.
- Config Server 백엔드: git(`${CONFIG_REPO_URI}`, 검색 경로 root/`dynamic`/`infrastructure`, label `main`) + Vault(AppRole, KV v2 `secret`, Transit 서명). (`spring-cloud-config/.../bootstrap/src/main/resources/application.yml`)
- 설정 저장소 `git-config-repo/`:
  - `application.yml`: 모든 Config Client에 공통 병합되는 URI 레지스트리와 공유 REST/WebSocket 경로 계약
  - `dynamic/`(13): `api-gateway.yml`, `chat-service.yml`, `idgen.yml`, `jwt.yml`, `market-detection.yml`, `market-service.yml`, `notification-service.yml`, `oauth2-authorization-server.yml`, `oauth2-client.yml`, `outbox-poller.yml`, `upbit-connector.yml`, `user-service.yml`, `websocket-gateway.yml`
  - `infrastructure/`(8): `eureka-client.yml`, `eureka-server.yml`, `frontend.yml`, `kafka.yml`, `mongo.yml`, `monitoring.yml`, `mysql.yml`, `redis.yml`
- 실제 secret은 git-config-repo에 커밋되지 않고 `${...}` 플레이스홀더만 존재(Vault에서 주입). 보안 상세는 `.claude/rules/security.md` 참고.

---

## 10. 빌드 · CI · 배포 개요

> GitHub Actions 워크플로우 8개(CI·CD·config bus refresh·운영 테스트·정리)의 트리거·단계·배포 전략 상세는 **`docs/CI_CD.md`**.

- 확인한 `build.gradle` 78개, `application*.yml` 계열 24개(런타임 12 + 테스트 12).
- CI task(루트 `build.gradle`): 서비스별 `chatCi`·`userCi`·`marketCi`·`notificationCi`·`oauth2AuthorizationServerCi`·`oauth2ClientCi`·`websocketGatewayCi`·`apiGatewayCi`·`springCloudConfigCi`·`marketDetectionCi`·`upbitConnectorCi`·`outboxPollerCi`·`eurekaServerCi`, 전체 집계 `serviceCi`. 각 CI가 `:common:common-arch-test:test`(ArchUnit)를 포함. `commonCi`/`protobufCi`는 없음.
- 영향 모듈 계산: `scripts/ci/affected_modules.py`(CLI)와 `affected_modules_core.py`(계산 로직)가 변경 파일 → 영향 모듈 → Gradle/Docker 대상을 산출.
- GitHub Actions 8개(`.github/workflows/`): `ci-pr.yml`(PR 검증), `ci-merge.yml`(머지 승격/fallback), `ci-full-rebuild.yml`(수동 전체 재빌드), `cd.yml`(수동 배포), `pr-cleanup.yml`, `spring-cloud-config-bus.yml`, `production-environment-test.yml`, `self-hosted-runner-test.yml`.
- Dockerfile 13개(bootstrap/단일 실행 모듈마다, `FROM eclipse-temurin:17-jre`). **repo 내 docker-compose 파일은 없음**(compose는 별도 infra repo).
- proto 생성: `protobuf` 모듈이 `com.google.protobuf`로 stub 생성 후 `protos`를 mavenLocal에 publish.

---

## 11. 근거 색인 (주요)

| 대상 | 근거 |
|---|---|
| 모듈 정의 | `settings.gradle` |
| convention plugin | `build-logic/src/main/groovy/*.gradle` |
| CI task | 루트 `build.gradle` |
| 계약 enum | `RedisKey` · `KafkaTopic` · `KafkaHeaderKey` · `StompDestination` · `JwtClaimKey` (`common-core`) |
| Outbox/DLQ | `Outbox` · `Dlq` · `JpaOutboxAdapter` · `JpaDlqAdapter` (`common-outbox`), `OutboxEventScheduler` · `DlqEventScheduler` · `KafkaEventPublisher` (`outbox-poller`) |
| Read Replica | `ReadReplica` · `ReadReplicaAspect` · `DataSourceContextHolder` · `ReplicationRoutingDataSource` (`common-jpa`) |
| gRPC proto | `protobuf/src/main/proto/{market,chatmessage,user,auth}/v1/*.proto` |
| Gateway | `ReactiveRouteConfig` · `ReactiveSecurityConfig` · `ReactiveJwtDecoderConfig` · `CorsConfig` · `RateLimitConfig` |
| STOMP | `StompConfig` |
| 설정 저장소 | `git-config-repo/{dynamic,infrastructure}/` |
