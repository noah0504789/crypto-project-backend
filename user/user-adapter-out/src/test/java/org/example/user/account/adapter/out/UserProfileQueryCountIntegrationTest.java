package org.example.user.account.adapter.out;

import org.example.common.id.SnowflakeIdProvider;
import org.example.common.id.properties.IdGenProperties;
import org.example.common.test.config.TestBootApplication;
import org.example.user.account.application.service.result.UserProfileResult;
import org.example.user.account.domain.model.User;
import org.example.user.role.domain.model.RoleEnum;
import org.example.user.role.domain.model.UserRole;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 영속성 컨텍스트를 비운 상태에서 프로필 조회가 실제로 몇 번, 어떤 SQL 을 내는지 확인한다. */
@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.session_factory.statement_inspector=org.example.user.account.adapter.out.CapturedSql",
        "idgen.epoch=2024-01-01T00:00:00Z",
        "idgen.datacenter-id=1",
        "idgen.worker-id=1"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ContextConfiguration(classes = {TestBootApplication.class, UserProfileQueryCountIntegrationTest.JpaConfig.class})
class UserProfileQueryCountIntegrationTest {

    private static final Set<UserRole> USER_AND_ADMIN = Set.of(
            new UserRole(RoleEnum.USER, Instant.parse("2026-01-01T00:00:00.123Z")),
            new UserRole(RoleEnum.ADMIN, Instant.parse("2026-02-01T00:00:00.456Z"))
    );

    private static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("user_db")
            .withReuse(true);

    @DynamicPropertySource
    static void mysql(DynamicPropertyRegistry registry) {
        MYSQL.start();
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
    }

    @Autowired
    private TestEntityManager em;

    @Autowired
    private JpaUserAdapter adapter;

    @ParameterizedTest(name = "권한 {0}개")
    @ValueSource(ints = {0, 2})
    @DisplayName("프로필 조회는 권한 수와 무관하게 SELECT 한 번이고 권한 테이블을 읽지 않으며, 응답 값은 도메인 복원과 같다")
    void profile_singleSelectWithoutRoles(int roleCount) {
        Set<UserRole> roles = roleCount == 0 ? Set.of() : USER_AND_ADMIN;
        UUID publicId = saveUser("user" + roleCount + "@example.com", "user" + roleCount, roles);
        clearContextAndSql();

        UserProfileResult profile = adapter.findProfileByPublicId(publicId).orElseThrow();

        assertThat(CapturedSql.selects()).singleElement().satisfies(sql -> assertThat(sql).doesNotContain("user_role"));
        User restored = adapter.findByPublicId(publicId).orElseThrow();
        assertThat(profile).isEqualTo(new UserProfileResult(
                restored.getPublicId(), restored.getNickname(), restored.getEmail(), restored.getCreatedAt()));
    }

    @Test
    @DisplayName("없는 사용자의 프로필은 비어 있다")
    void profile_emptyWhenAbsent() {
        assertThat(adapter.findProfileByPublicId(UUID.randomUUID())).isEmpty();
    }

    @Test
    @DisplayName("gRPC 이메일 조회는 SELECT 한 번으로 권한과 부여 시각을 모두 돌려준다")
    void emailLookup_returnsAllRoles() {
        saveUser("roles@example.com", "roles", USER_AND_ADMIN);
        clearContextAndSql();

        User user = adapter.findByEmailWithRoles("roles@example.com").orElseThrow();

        assertThat(user.getRoles()).containsExactlyInAnyOrderElementsOf(USER_AND_ADMIN);
        assertThat(CapturedSql.selects()).hasSize(1);
    }

    @Test
    @DisplayName("[측정] 수정용 도메인 복원(findByPublicId)은 사용자와 권한을 SELECT 두 번으로 읽는다")
    void domainRestore_loadsRoles() {
        UUID publicId = saveUser("many@example.com", "many", USER_AND_ADMIN);
        clearContextAndSql();

        User user = adapter.findByPublicId(publicId).orElseThrow();

        assertThat(user.getRoles()).containsExactlyInAnyOrderElementsOf(USER_AND_ADMIN);
        assertThat(CapturedSql.selects()).hasSize(2)
                .anySatisfy(sql -> assertThat(sql).contains("user_role"));
    }

    private UUID saveUser(String email, String nickname, Set<UserRole> roles) {
        User user = User.rehydrate(null, UUID.randomUUID(), null, email, nickname, null, roles, null, null);
        JpaUser saved = em.persist(JpaUser.fromDomain(user));
        return saved.getPublicId();
    }

    private void clearContextAndSql() {
        em.flush();
        em.clear();
        CapturedSql.clear();
    }

    @Configuration
    @EntityScan(basePackages = "org.example.user")
    @EnableJpaRepositories(basePackages = "org.example.user")
    @EnableConfigurationProperties(IdGenProperties.class)
    @Import({JpaUserAdapter.class, SnowflakeIdProvider.class})
    static class JpaConfig {
    }
}
