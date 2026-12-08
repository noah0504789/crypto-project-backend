# crypto-project-backend

가상화폐 시장의 **급격한 가격 변동을 실시간으로 탐지·알림**하고, 코인별 **오픈채팅**을 제공하는 Spring Cloud 기반 MSA 백엔드.

- 언어/프레임워크: **Java 17 · Spring Boot 3.4.0 · Spring Cloud 2024.0.2**
- 아키텍처: **헥사고날(포트/어댑터) 멀티모듈**, 실행 서비스 **13개**
- 인프라: Eureka(디스커버리) · Spring Cloud Config(+Vault) · gRPC · Kafka(Cloud Stream/Streams) · MySQL · MongoDB · Redis Cluster
- 프론트엔드: [crypto-project-frontend](https://github.com/noah0504789/crypto-project-frontend) (React 19 · Vite)
- 인프라: [crypto-project-infra](https://github.com/noah0504789/crypto-project-infra)

---

## 1. 프로젝트 기획

### 기획 의도
- 가상화폐 시장은 **변동성이 크고 이벤트에 민감**하다.
- 급격한 가격 변동이 발생하면 **원인을 빠르게 파악**해야 한다.
- **자산 변동을 실시간으로 추적**하고, **관련 뉴스와 주요 이벤트를 제공**하여 사용자가 빠르게 대응할 수 있도록 지원한다.

### 구현된 핵심 기능
| 도메인 | 내용 |
| --- | --- |
| 가격 알림 | 코인별 변화율 임계값(3%/5%/7%) 설정 → 초과 시 실시간 알림 |
| 실시간 알림 | 탐지 이벤트를 사용자별로 fan-out 저장 + STOMP 웹 푸시 |
| 오픈채팅 | 코인 주제 오픈채팅방 CRUD·실시간 메시지(STOMP, 낙관적 전송) |
| 계정/인증 | OAuth2 소셜 로그인(Google/Kakao), 프로필 관리, JWT |

> 시스템 전체 구조·모듈 관계는 [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md), 주요 요청/이벤트 흐름은 [`docs/SERVICE_FLOWS.md`](docs/SERVICE_FLOWS.md), 문서 인덱스는 [`docs/README.md`](docs/README.md) 참고.

---

## 2. 시스템 구조

![시스템 구조 — 브라우저는 api-gateway 하나로 들어오고, 도메인 서비스끼리는 Outbox → Kafka 이벤트를 기본으로 결과가 바로 필요한 곳만 gRPC 로 묻는다. 시세는 upbit-connector 가 수집해 market-detection 이 Kafka Streams 로 탐지한다.](docs/images/system-architecture.svg)

### 모듈 설명

| 서비스 | 역할 |
| --- | --- |
| [`api-gateway`](docs/modules/API_GATEWAY.md) | 모든 요청이 들어오는 유일한 입구. 토큰을 검증하고(JWKS 서명 확인 · 블랙리스트 gRPC 조회) 사용자 ID 를 헤더에 실어, Eureka 로 찾은 서비스에 넘긴다. |
| [`websocket-gateway`](docs/modules/WEBSOCKET_GATEWAY.md) | 실시간 메시지 창구. 브라우저와 STOMP 연결을 유지하고, Kafka 로 받은 이벤트를 자기에게 연결된 사용자에게만 보낸다. |
| [`oauth2-client`](docs/modules/OAUTH2_CLIENT.md) | 소셜 로그인과 내부 토큰을 잇는 다리. Google · Kakao OIDC 로그인 결과를 내부 토큰으로 바꿔(토큰 교환) 프론트에 준다. |
| [`oauth2-authorization-server`](docs/modules/OAUTH2_AUTHORIZATION_SERVER.md) | 내부 토큰 발급처. 토큰을 발급해 Redis 에 저장하고, 서명은 Vault 에 맡긴다. |
| [`user`](docs/modules/USER.md) | 계정 관리. 가입 · 프로필을 MySQL 에 두고, 다른 서비스에는 gRPC 로 연다. |
| [`chat`](docs/modules/CHAT.md) | 채팅방 · 메시지 관리. Mongo 에 저장하고 Redis 캐시로 읽는다. 메시지 저장은 Kafka 이벤트로 미뤄 묶어서 쓴다. |
| [`market`](docs/modules/MARKET.md) | 마켓 · 가격 알림 설정 관리. MySQL 에 두고 로컬 캐시로 읽으며, 알림 받을 사용자를 gRPC 로 알려 준다. |
| [`notification`](docs/modules/NOTIFICATION.md) | 알림 관리. 탐지 이벤트를 받아 수신자마다 알림을 만들어 Mongo 에 저장하고, 실시간 전달 이벤트를 낸다. |
| [`outbox-poller`](docs/modules/OUTBOX_POLLER.md) | 이벤트 발행 릴레이. 각 서비스가 DB 에 남긴 이벤트를 읽어 Kafka 로 보내고, 브로커가 받았는지 확인한다. |
| [`upbit-connector`](docs/modules/UPBIT_CONNECTOR.md) | 시세 수집기. Upbit WebSocket 시세를 받아 Kafka 로 흘려보낸다. |
| [`market-detection`](docs/modules/MARKET_DETECTION.md) | 급변 탐지기. Kafka Streams 로 시세 변동률을 계산해 임계값을 넘으면 이벤트를 낸다. |
| [`config-server`](docs/modules/SPRING_CLOUD_CONFIG.md) | 설정 · 서명 창구. git · Vault 의 설정을 서비스에 내려주고, JWT 서명을 대신한다. |
| [`eureka-server`](docs/modules/EUREKA_SERVER.md) | 서비스 위치 등록부. 서비스가 뜰 때 등록하고, 호출하는 쪽이 여기서 주소를 찾는다. |

공통 모듈(`common/*`)은 [`docs/modules/COMMON.md`](docs/modules/COMMON.md) 참고.

---

## 3. 외부 API

외부 시스템 연동과 Upbit 시세 수집 흐름은 [`docs/EXTERNAL_APIS.md`](docs/EXTERNAL_APIS.md)에서 확인할 수 있습니다.

---

## 4. 기능 시연

> 실제 서비스 환경에서 주요 기능의 정상 처리 및 예외 처리 과정을 시연합니다.  
> 전체 테스트 절차와 기대 결과는 [`docs/SCENARIO_TEST.md`](docs/SCENARIO_TEST.md)에서 확인할 수 있습니다.

| 기능 | 시연 내용 |
| --- | --- |
| OAuth2 소셜 로그인 | Google·Kakao OAuth2 인증, JWT 발급, 로그인 완료 후 서비스 이동 |
| 프로필 수정 | 닉네임 변경 성공 및 중복 닉네임 검증·실패 처리 |
| 채팅방 관리 | 채팅방 목록·상세 조회, 생성·수정·삭제 |
| 채팅 메시지 | STOMP 실시간 송수신, 채팅방별 최신 메시지·읽지 않은 메시지 뱃지 갱신, 입장·메시지 확인에 따른 읽지 않은 상태 변경, 커서 기반 과거 메시지 조회 |
| 가격 알림 및 실시간 알림 | 코인별 가격 변화율 임계값 설정, Upbit WebSocket 시세 수집, Kafka Streams 분석 및 임계값 초과 탐지, 사용자별 알림 저장·STOMP 전달, 헤더 뱃지·알림 목록 반영 |

### 시연 영상

<details>
<summary>🎬 Google 로그인 시연 영상 보기</summary>

<br>

https://github.com/user-attachments/assets/8d53af31-2331-4a93-9a62-aafbd23cc6d9

</details>

<details>
<summary>🎬 Kakao 로그인 시연 영상 보기</summary>

<br>

https://github.com/user-attachments/assets/5fad85c7-f7a3-4d3d-8de4-d9ab03a32702

</details>

---

<details>
<summary>🎬 프로필 수정 성공 시연 영상 보기</summary>

<br>

https://github.com/user-attachments/assets/a5b7c911-9e04-443b-a097-49dfc8b1438e

</details>

<details>
<summary>🎬 닉네임 중복 검증 시연 영상 보기</summary>

<br>

https://github.com/user-attachments/assets/c65041d4-5a7c-4688-ab9b-bcd6b5617dd2

</details>

---

<details>
<summary>🎬 채팅방 관리 시연 영상 보기</summary>

<br>

https://github.com/user-attachments/assets/e37228e6-87f7-41bc-8db9-d7c36c7c389e

</details>

---

<details>
<summary>🎬 채팅 메시지 시연 영상 보기</summary>

<br>

https://github.com/user-attachments/assets/3d19a575-a2f5-4500-87e9-ac5ddec08ad4

</details>

---

<details>
<summary>🎬 가격 알림 및 실시간 알림 시연 영상 보기</summary>

<br>

https://github.com/user-attachments/assets/441ca20c-0091-4350-bf14-3548cd3c5ad0

</details>

---

## 5. 문서

| 문서 | 내용 |
| --- | --- |
| [`docs/README.md`](docs/README.md) | 문서 인덱스(전체 지도) |
| [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) | 전체 구조·모듈 관계·서비스 카탈로그·계약 |
| [`docs/SERVICE_FLOWS.md`](docs/SERVICE_FLOWS.md) | 주요 요청/이벤트 흐름 |
| [`docs/CODE_STYLE.md`](docs/CODE_STYLE.md) | 코드 작성/리팩토링 기준 |
| [`docs/CI_CD.md`](docs/CI_CD.md) | CI(affected 빌드)·CD(배포) 파이프라인 |
| [`docs/SCENARIO_TEST.md`](docs/SCENARIO_TEST.md) | 화면 카테고리별 시연/연동 테스트 시나리오 |
| [`docs/modules/`](docs/modules/) | 모듈별 상세 문서(서비스 13개 + common) |
| [`TODO.md`](TODO.md) | 미해결 확인/결정 항목 단일 관리처 |

빌드·테스트·CI task는 `docs/CI_CD.md`와 루트 `build.gradle` 참고(예: 서비스별 `./gradlew <service>Ci`).
