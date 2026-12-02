# CI / CD

이 문서는 `.github/workflows/`의 GitHub Actions 워크플로우 8개를 사람이 읽기 위해 정리한 것이다. 근거는 각 워크플로우 YAML과 `scripts/ci/`이며, 값·의도를 코드만으로 판단할 수 없는 항목은 §7 `확인 필요`로 분리했다. 빌드/CI Gradle task 개요는 `docs/ARCHITECTURE.md §10`, 배포 스크립트 실체는 이 저장소가 아니라 별도 infra 저장소에 있다.

## 1. 워크플로우 개요

| 이름 | 파일 | 트리거 | 러너 | 목적 |
|---|---|---|---|---|
| Backend PR CI | `ci-pr.yml` | PR→main | `ubuntu-24.04` | 영향 모듈 빌드·테스트와 PR 이미지 생성 |
| Backend Merge CI | `ci-merge.yml` | push→main | `ubuntu-24.04` | PR 이미지 승격 또는 영향 모듈 fallback 빌드 |
| Backend Full Rebuild | `ci-full-rebuild.yml` | 수동 | `ubuntu-24.04` | 전체 서비스 검증과 영향 Docker 이미지 재빌드 |
| PR cleanup | `pr-cleanup.yml` | PR closed | `ubuntu-latest` | `pr-<번호>` 태그·브랜치 캐시 삭제 |
| Backend CD | `cd.yml` | 수동만 | self-hosted `[local, backend]` · env `production` | 서비스별 운영 배포 |
| Spring Cloud Config Bus Refresh | `spring-cloud-config-bus.yml` | push→main (`git-config-repo/**`) | self-hosted · env `production` | 동적 설정 변경 시 busrefresh |
| Production Environment Test | `production-environment-test.yml` | 수동 | self-hosted · env `production` | production 승인·환경 스모크 |
| Self-hosted Runner Test | `self-hosted-runner-test.yml` | 수동 | self-hosted `[local, backend]` | 러너 연결 확인 |

`environment: production`인 워크플로우는 GitHub Environment 보호 규칙(승인)을 거친다.

## 2. Backend CI (`ci-*.yml`)

**두 축이다.** ① 변경 영향 모듈만 빌드한다(`scripts/ci/affected_modules.py`). ② **PR 과 머지에서 같은 내용을 두 번 빌드하지 않는다.**

PR, main push, 수동 전체 재빌드를 각각 별도 workflow로 분리한다. 각 파일에는 해당 이벤트의 job만 두며, 공통 셋업(Java·Gradle·Python·실행 권한)은 `.github/actions/setup-build` composite action 에 있다.

| 파일 | job · name | 트리거 | 하는 일 |
|---|---|---|---|
| `ci-pr.yml` | `pull-request-ci` · `Affected module CI` | `pull_request` | affected Gradle CI → Docker 빌드 → `pr-<번호>` 태그로 push |
| `ci-merge.yml` | `merge-ci` · `Promote or rebuild` | `push`(main) | tree 비교 후 **승격** 또는 풀빌드 |
| `ci-full-rebuild.yml` | `full-rebuild` · `Full rebuild (manual)` | `workflow_dispatch` | `serviceCi`(전체) + Docker 빌드·push |

> **`pull-request-ci` 의 `name` 을 바꾸지 않는다.** 룰셋 `main-protection` 의 required status check 가 `"Affected module CI"` 를 참조한다. 어긋나면 모든 PR 이 머지 불가가 된다.

### 2.1 중복 빌드 제거 (승격)

머지 커밋의 **tree 해시**가 PR head 의 tree 와 같으면 파일 내용이 비트 단위로 동일하다는 뜻이다. PR 에서 이미 검증·빌드했으므로 다시 만들지 않고 이미지 태그만 옮긴다.

```
merge-ci:
  PR 번호를 커밋 subject "… (#N)" 에서 추출
  → GitHub API 로 PR head 의 tree 해시 조회      (브랜치가 삭제돼도 조회된다)
  → main 의 tree 와 비교
      같으면  : docker buildx imagetools create 로 :<sha7>·:latest 태그만 추가 (레이어 전송 없음)
      다르면  : 지금까지처럼 affected Gradle CI + Docker 빌드·push
```

안전 근거: 룰셋의 `strict_required_status_checks_policy: true`(브랜치 최신 강제) 때문에 squash 후 tree 일치가 거의 항상 성립한다. 중간에 다른 PR 이 머지돼 내용이 달라지면 tree 가 어긋나 **자동으로 풀빌드로 떨어진다.**

**승격은 최적화지 필수 경로가 아니다.** `pr-<번호>` 이미지가 없거나 태그 조작이 실패하면 경고만 남기고 풀빌드로 전환한다. 승격 실패가 main 을 깨뜨리지 않는다.

Docker 대상 서비스가 없는 docs-only PR은 승격할 이미지가 없으므로 승격 단계를 건너뛴다. 이때 PR과 main의 tree가 같으면 재사용 성공으로 간주해 Gradle fallback도 실행하지 않는다. Docker 대상이 있을 때만 승격 결과를 fallback 판정에 포함한다.

> required status check 는 **PR 시점만** 검사한다. 승격 경로는 머지 후에만 존재하므로 PR 에서 검증될 수 없고, 여기서 실패하면 이미 머지된 뒤다. 그래서 이 경로는 게이트가 아니라 **폴백**으로 설계했다.

### 2.2 Docker 태그 규칙

| 시점 | 태그 | 비고 |
|---|---|---|
| PR | `pr-<PR번호>` | `latest` 안 붙임(미머지 코드). push 마다 덮어써 태그가 쌓이지 않는다 |
| 머지 | `<sha7>`, `latest` | 승격이면 태그만 추가, 아니면 새로 빌드해 push |
| fork PR | (push 안 함) | 시크릿을 못 받는다. 빌드만 해 Dockerfile 유효성만 확인 |

PR 태그 정리는 경로가 둘로 나뉜다. **머지는 `push`(main)와 `pull_request: closed` 두 이벤트를 동시에 발생시키므로**, 정리를 별도 워크플로에만 두면 승격보다 먼저 태그를 지워 승격이 깨진다(#207 에서 실제 발생).

| 경우 | 누가 지우나 |
|---|---|
| 머지됨 | `ci-merge.yml`이 **승격 직후 같은 job 안에서** — 순서 보장 |
| 머지 없이 닫힘 | `pr-cleanup.yml`(§5) — 승격이 없어 경쟁 없음 |

`<sha7>`·`latest` 는 어느 경로에서도 건드리지 않는다.

### 2.3 빌드 캐시

`gradle.properties` 의 `org.gradle.caching=true` 로 task 출력을 재사용하고, `gradle/actions/setup-gradle` 이 그 캐시를 GitHub Actions 캐시에 보존한다.

`actions/setup-java` 의 `cache: gradle` 은 쓰지 않는다 — `~/.gradle` 전체를 한 키(gradle 파일 해시)로 다루는 **의존성 캐시**라, 키가 그대로면 저장을 건너뛰어 그 실행에서 만든 build cache 항목이 유실된다. `setup-gradle` 은 Gradle 전용이라 항목을 증분 저장하고 stale 항목을 정리한다.

`cache-read-only` 는 기본값(기본 브랜치가 아니면 읽기 전용)을 쓴다. PR 브랜치마다 수백 MB 가 쌓이는 것을 막고 PR 은 main 캐시를 읽기만 한다. 저장소 캐시 한도는 10GB 이며 초과 시 LRU 로 축출된다. `clean` 을 해도 입력 해시가 같은 task 는 캐시에서 복원되며, `test` task 도 대상이라 안 바뀐 서비스의 Testcontainers 기동이 통째로 사라진다.

**`org.gradle.parallel` 은 켜지 않는다.** 여러 모듈의 `BootSmokeTest` 가 Testcontainers 를 동시에 띄우며 기동 타임아웃으로 CI 가 깨졌고, 전체 시간도 오히려 늘었다(실측 7분 → 13분).

GitHub Actions 캐시는 브랜치 스코프라 **PR 이 만든 캐시를 머지 실행이 읽지는 못한다.** 캐시는 각 실행을 빠르게 할 뿐이고, 중복 제거는 §2.1 이 담당한다.

**main 캐시는 `Warm Gradle dependency cache` 단계가 채운다.** 머지는 대부분 §2.1 승격 경로라 Gradle 을 돌리지 않고, 풀빌드도 영향 모듈 의존성만 받는다. 이대로면 main 이 빈·반쪽 캐시를 저장하고, 읽기 전용인 PR 이 의존성을 매번 Maven Central 에서 다시 받다가 rate limit(HTTP 429)에 걸린다. 그래서 `ci-merge.yml` 은 경로와 무관하게 루트 `resolveDependencies`(컴파일 없이 전 모듈의 외부 의존성만 해석)와 `spotlessCheck` 를 실행한다. Spotless 포맷터(`google-java-format`)는 프로젝트 의존성이 아니라 `spotlessJava` task 를 만들 때 따로 받으므로 `resolveDependencies` 에 잡히지 않는다. main 에서는 ratchet 기준이 자기 자신이라 검사할 파일이 없어 금방 끝나지만, task 를 만드는 과정에서 포맷터가 캐시에 들어간다. 이 단계는 의존성 캐시(②)만 채우고 build cache(①)는 채우지 않는다. 7일간 main 실행이 없으면 GitHub 가 캐시를 지우므로, 그 뒤 첫 PR 은 다시 전부 받는다.

### 2.3.1 캐시 종류 정리

여러 캐시가 얽혀 있어 혼동하기 쉽다. **①②는 "무엇을 담나", ③은 "어떻게 실행 간에 살아남나"** 로 층이 다르다.

| # | 이름 | 담는 것 | 위치 | 판정 기준 | 이 저장소 설정 |
|---|---|---|---|---|---|
| ① | Gradle **build cache** | task **출력**(class·테스트 결과) | `~/.gradle/caches/build-cache-1` | **task 입력 해시**(소스·클래스패스·옵션) | `gradle.properties` 의 `org.gradle.caching=true` |
| ② | Gradle **의존성 캐시** | 내려받은 jar | `~/.gradle/caches/modules-2` | 좌표+버전 | Gradle 기본(항상) |
| ③ | **GitHub Actions 캐시** | ①②를 압축해 보관 | GitHub 별도 저장소(**10GB**) | 액션이 정한 키 | `gradle/actions/setup-gradle` |
| ④ | Gradle up-to-date | (캐시 아님) `build/` 산출물 | 작업 디렉토리 | 입력·출력 변경 여부 | 자동. **CI 는 매번 새 머신이라 항상 없음** |
| ⑤ | Docker 레이어 캐시 | 이미지 레이어 | buildx | Dockerfile 명령·컨텍스트 | **사용 안 함** |

```
러너 VM (실행마다 생성, 끝나면 파괴)
 └─ ~/.gradle/caches/
      ├─ build-cache-1/   ①
      └─ modules-2/       ②
            ↑ 시작 시 복원 / 끝날 때 저장
            ↓
      GitHub Actions 캐시 저장소 ③   ← 유일하게 실행 간 살아남는다
```

**브랜치 스코프**는 ③의 접근 규칙이다. `main` 캐시는 PR 실행이 읽을 수 있지만 그 반대는 안 되고, PR 끼리도 서로 못 읽는다. 그래서 `cache-read-only` 기본값으로 PR 브랜치는 캐시를 만들지 않게 두고, 닫힌 PR 의 잔여 캐시는 `pr-cleanup.yml` 이 지운다(§5). 한도 초과 시 LRU 로 축출되므로 방치하면 유용한 `main` 캐시가 밀려난다.

### 2.4 diff base

| 트리거 | base | head |
|---|---|---|
| pull_request | `origin/<base_ref>` | `github.sha` |
| workflow_dispatch | `inputs.base_ref` | `github.sha` |
| push | `github.event.before` | `github.sha` |

`fetch-depth: 0` 은 diff 계산에 전체 히스토리가 필요해서다. 시크릿은 `DOCKERHUB_USERNAME`, `DOCKERHUB_TOKEN`(태그 삭제를 위해 **Delete 스코프 필요**). Dockerfile 은 각 실행 모듈 디렉토리(`<service>/Dockerfile`).

## 3. Backend CD (`cd.yml`)

**수동 전용 운영 배포**. self-hosted 러너 `[local, backend]` + `environment: production`(승인 게이트).

- 입력:
  - `service`: 배포 대상(choice, 13종)
  - `image_tag`: 배포할 Docker 태그(기본 `latest`)
  - `scale`: blue/green 서비스의 목표 컨테이너 수(`current` 또는 `1`~`5`). recreate 계열은 무시됨.
- 흐름: 입력 출력 → Docker 접근 확인 → infra 저장소 갱신(`INFRA_REPO_DIR`에서 `git pull --ff-only`) → `$INFRA_REPO_DIR/service`에서 서비스별 배포 스크립트 실행.
- **배포 스크립트는 이 저장소에 없다.** infra 저장소의 `service/scripts/deploy/*.sh`를 호출한다.

- 서비스별 배포 전략:

  | 전략 | scale | 대상 서비스 |
  |---|---|---|
  | validated-recreate | 무시 | config, eureka-server, api-gateway, oauth2-authorization-server, oauth2-client |
  | safe recreate | 무시 | outbox-poller |
  | blue/green | 사용 | user, market, websocket-gateway, chat |

- 시크릿: `DOCKERHUB_USERNAME`, `DEPLOY_TOKEN`, `VAULT_ROLE_ID`, `VAULT_SECRET_ID`. 변수(vars): `INFRA_REPO_DIR`, `CONFIG_REPO_URI`.
- 입력 검증: `INFRA_REPO_DIR`/시크릿/입력 공백 여부, `scale`이 `current` 또는 양의 정수인지 확인 후 진행.

## 4. Spring Cloud Config Bus Refresh (`spring-cloud-config-bus.yml`)

설정 저장소(`git-config-repo/**`) 변경이 main에 push되면 실행돼, **동적 설정을 재배포·재시작 없이 실행 중인 전 서비스에 반영**한다. Config Server 내부(bus/JWKS/서명) 상세는 `docs/modules/SPRING_CLOUD_CONFIG.md §6.1`.

### 왜 필요한가
런타임 설정은 서비스에 로컬 `application-*.yml`이 없고 전부 Config Server(→ `git-config-repo`)에서 로드된다(`docs/ARCHITECTURE.md §9`). 값 하나 바꿀 때마다 서비스를 재배포/재시작하면 비용·다운타임이 크다. 자주 조정되는 **동적 값**(`git-config-repo/dynamic/`: 라우팅·CORS·임계값·경로·TTL 등)은 커밋 push만으로 즉시 반영하고 싶다 → Spring Cloud Bus의 busrefresh.

예: `git-config-repo/dynamic/market-detection.yml`의 변동률 임계값이나 `api-gateway.yml`의 라우팅/CORS를 바꿔 main에 push하면, 재배포 없이 실행 중인 인스턴스가 새 값을 재로딩한다.

### 어떻게 동작하나
- 실행 서비스 11개(**eureka-server·upbit-connector 제외**)와 Config Server가 모두 `spring-cloud-starter-bus-kafka`를 포함해 **같은 Kafka Bus에 연결**돼 있다(각 `*-bootstrap/build.gradle`). `upbit-connector`는 수집 파이프라인이 기동 시 조립돼 busrefresh로 값이 바뀌지 않으므로 의도적으로 제외했다(→ `docs/modules/UPBIT_CONNECTOR.md` §7.1).
- Config Server는 busrefresh 액추에이터를 노출한다(`management.endpoints.web.exposure.include: health,info,busrefresh`).
- `POST /actuator/busrefresh` → Config Server가 `RefreshRemoteApplicationEvent`를 Kafka Bus로 **브로드캐스트** → Bus에 붙은 모든 서비스가 수신 → 각자 Config Server에서 설정을 **재조회**하고 빈을 리바인딩한다. (로컬 `/actuator/refresh`가 호출된 단일 인스턴스만 갱신하는 것과 달리, `busrefresh`는 bus 전체에 전파된다.)
- 갱신되는 값은 `@ConfigurationProperties` 바인딩(예: `*Properties`)이다. 이 코드베이스는 `@RefreshScope`를 쓰지 않으므로(0건), refresh 시 `@ConfigurationProperties` 리바인딩으로 반영된다.

### end-to-end 연동
```
git-config-repo/dynamic/*.yml 수정 → main push
 → GitHub Actions(spring-cloud-config-bus.yml): 변경 파일을 dynamic/infrastructure로 분류
 → dynamic만 변경: curl -X POST $CONFIG_SERVER_URL/actuator/busrefresh
 → Config Server: RefreshRemoteApplicationEvent를 Kafka Bus로 브로드캐스트
 → 각 서비스(bus 참여): Config Server 재조회 → @ConfigurationProperties 리바인딩
```

### 트리거·분기 규칙
- 트리거: `push`(main), `paths: git-config-repo/**`. 러너 self-hosted, env `production`.
- 변경 파일을 `dynamic/`·`infrastructure/`로 분류:
  - **동적만 변경** → busrefresh 호출.
  - **인프라 변경 포함** → busrefresh **스킵**(로그만). 인프라 설정은 재배포가 필요.
  - 둘 다 아니면 아무것도 안 함.
- 인프라+동적을 한 커밋에 섞으면 busrefresh는 스킵되지만, 인프라 변경이 유발하는 재배포에서 서비스가 Config Server의 동적 값까지 다시 읽으므로 동적 변경도 반영된다. busrefresh는 **동적-only 변경을 재배포 없이 반영하기 위한 최적화**다.

### 보안·설정
- 변수 `CONFIG_SERVER_URL`, 시크릿 `DEPLOY_TOKEN`. 워크플로우는 `X-Deploy-Token` 헤더를 함께 보낸다.
- 단, config server의 앱 계층 `DeploymentControlAuthFilter`(`common-actuator-webmvc`)는 **`/internal/deployment/**`만 검사**하고 `/actuator/busrefresh`는 대상이 아니다. 모듈에 `SecurityFilterChain`도 없어(→ `docs/modules/SPRING_CLOUD_CONFIG.md §12`) busrefresh는 앱 계층 인증이 사실상 없고 **네트워크 격리에 의존**한다 → **TODO 1.10**.

## 5. 운영 유틸 워크플로우

- `production-environment-test.yml`: 수동, self-hosted + env `production`. 러너/사용자/날짜만 출력 — **production Environment 승인 흐름과 러너 동작을 점검하는 스모크 테스트**.
- `self-hosted-runner-test.yml`: 수동, self-hosted(환경 게이트 없음). hostname/whoami/uname/docker 버전 출력 — **러너 연결·도구 확인용**.
- `pr-cleanup.yml`: PR 이 닫히면 두 가지를 정리한다.
  - `delete-pr-tags`: **머지되지 않은** PR(`merged == false`)의 `pr-<번호>` 이미지 태그. 머지된 PR 은 `ci-merge.yml`이 승격 직후 처리한다(§2.2).
  - `delete-pr-caches`: 그 PR 의 브랜치 스코프 GitHub Actions 캐시(`refs/pull/<N>/merge`). 머지 여부와 무관하게 실행한다. `actions: write` 권한이 필요하다. 대상 이미지는 각 실행 모듈 `build.gradle` 의 `ext.dockerImageName` 에서 읽는다(정본). `<sha7>`·`latest` 는 건드리지 않는다.
  - **실패해도 job 을 죽이지 않는다**(경고만). 정리 실패가 개발 흐름을 막지 않게 한 것이며, `DOCKERHUB_TOKEN` 에 Delete 스코프가 없으면 403 경고가 남는다.
  - fork PR 은 대상에서 제외된다(시크릿 없음 → 애초에 push 되지 않았다).

## 6. 시크릿 · 변수 · 스크립트

- GitHub Secrets: `DOCKERHUB_USERNAME`, `DOCKERHUB_TOKEN`(태그 삭제를 위해 **Read/Write/Delete** 스코프), `DEPLOY_TOKEN`, `VAULT_ROLE_ID`, `VAULT_SECRET_ID`.
- GitHub Variables(vars): `INFRA_REPO_DIR`, `CONFIG_REPO_URI`, `CONFIG_SERVER_URL`.
- CI 스크립트(`scripts/ci/`): `affected_modules.py`는 유일한 CLI 엔트리, `affected_modules_core.py`는 계산 로직이다. 변경 파일 → 영향 모듈 → Gradle task(`--mode build`) 또는 Docker 대상(`--mode docker`)을 산출한다.
- Dockerfile: 각 실행 모듈 디렉토리(`docs/ARCHITECTURE.md §10`, 13개). docker-compose·배포 스크립트는 별도 infra 저장소.

## 7. 확인 필요

확인 필요·미결 항목의 단일 관리처는 `TODO.md`다(이 문서는 번호만 참조).

- CD 배포 대상 드롭다운(`cd.yml`)은 실행 서비스 13종을 모두 포함한다(2026-08-19 확인).
