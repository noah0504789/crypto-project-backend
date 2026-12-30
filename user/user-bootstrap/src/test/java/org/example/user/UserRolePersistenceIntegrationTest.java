package org.example.user;

import org.example.common.test.testcontainer.KafkaTestContainerInitializer;
import org.example.user.account.application.port.in.UserCommandUseCase;
import org.example.user.account.application.port.in.UserQueryUseCase;
import org.example.user.account.application.port.out.UserPersistencePort;
import org.example.user.account.application.service.command.SignUpLocalCommand;
import org.example.user.account.application.service.command.SignUpOauth2Command;
import org.example.user.account.application.service.command.UpdateProfileCommand;
import org.example.user.account.domain.model.User;
import org.example.user.role.domain.model.RoleEnum;
import org.example.user.role.domain.model.UserRole;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Hibernate 가 만든 테이블이 아니라 운영과 같은 schema.sql 위에서 역할 저장을 확인한다. */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "grpc.server.port=0",
                "spring.sql.init.mode=always",
                "spring.jpa.hibernate.ddl-auto=none",
                "spring.jpa.properties.hibernate.session_factory.statement_inspector=org.example.user.UserRolePersistenceIntegrationTest$RoleWrites"
        })
@ContextConfiguration(initializers = KafkaTestContainerInitializer.class)
class UserRolePersistenceIntegrationTest {

    private static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("user")
            .withUsername("root")
            .withPassword("rootpass");

    @DynamicPropertySource
    static void mysql(DynamicPropertyRegistry registry) {
        MYSQL.start();
        registry.add("spring.datasource.write.url", () -> MYSQL.getJdbcUrl() + "?serverTimezone=UTC");
        registry.add("spring.datasource.write.username", MYSQL::getUsername);
        registry.add("spring.datasource.write.password", MYSQL::getPassword);
    }

    @Autowired
    private UserCommandUseCase commands;

    @Autowired
    private UserQueryUseCase queries;

    @Autowired
    private UserPersistencePort users;

    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void setUp() throws SQLException {
        execute("DELETE FROM `user`.`user`");
        RoleWrites.STATEMENTS.clear();
    }

    @Test
    @DisplayName("로컬·OAuth2 가입은 USER 와 부여 시각을 저장하고, 다시 읽은 값이 저장 직후의 값과 같다")
    void signUp_persistsRoleWithGrantedAt() throws SQLException {
        // given
        Instant before = Instant.now().truncatedTo(ChronoUnit.MILLIS);

        // when
        User local = commands.signUpLocal(new SignUpLocalCommand("local@example.com", "local", "password"));
        User oauth2 = commands.signUpOauth2(new SignUpOauth2Command("sub", "oauth2@example.com", "oauth2"));

        // then
        for (User created : List.of(local, oauth2)) {
            User loaded = queries.findByEmailWithRoles(created.getEmail()).orElseThrow();
            assertThat(loaded.getRoles()).hasSize(1).isEqualTo(created.getRoles());
            assertThat(loaded.getRoleNames()).containsExactly("ROLE_USER");
            Instant grantedAt = loaded.getRoles().iterator().next().grantedAt();
            assertThat(grantedAt).isBetween(before, Instant.now());
            assertThat(storedGrantedAtMillis(created)).isEqualTo(grantedAt.toEpochMilli());
        }
    }

    @Test
    @DisplayName("닉네임을 수정해도 역할 행을 쓰지 않고 역할과 부여 시각이 그대로다")
    void updateNickname_keepsRoles() {
        // given
        User created = commands.signUpLocal(new SignUpLocalCommand("nick@example.com", "before", "password"));
        RoleWrites.STATEMENTS.clear();

        // when
        commands.updateProfile(new UpdateProfileCommand(created.getPublicId(), "after"));

        // then
        User loaded = queries.findByEmailWithRoles(created.getEmail()).orElseThrow();
        assertThat(loaded.getNickname()).isEqualTo("after");
        assertThat(loaded.getRoles()).isEqualTo(created.getRoles());
        assertThat(RoleWrites.STATEMENTS).isEmpty();
    }

    @Test
    @DisplayName("역할이 있는 회원을 다시 저장해도 역할 행을 지우거나 새로 넣지 않는다")
    void saveAgain_doesNotRewriteRoles() {
        // given
        User created = commands.signUpLocal(new SignUpLocalCommand("again@example.com", "again", "password"));
        User loaded = queries.findByEmailWithRoles(created.getEmail()).orElseThrow();
        loaded.addRole(RoleEnum.USER, Instant.now().plusSeconds(60).truncatedTo(ChronoUnit.MILLIS));
        RoleWrites.STATEMENTS.clear();

        // when
        users.save(loaded);

        // then
        assertThat(RoleWrites.STATEMENTS).isEmpty();
        assertThat(queries.findByEmailWithRoles(created.getEmail()).orElseThrow().getRoles()).isEqualTo(created.getRoles());
    }

    @Test
    @DisplayName("역할을 하나 더 주면 새 행만 넣고 기존 역할의 부여 시각은 유지한다")
    void addAnotherRole_insertsOnlyNewRow() {
        // given
        User created = commands.signUpLocal(new SignUpLocalCommand("admin@example.com", "admin", "password"));
        User loaded = queries.findByEmailWithRoles(created.getEmail()).orElseThrow();
        Instant grantedAt = Instant.parse("2026-01-01T00:00:00.123Z");
        loaded.addRole(RoleEnum.ADMIN, grantedAt);
        RoleWrites.STATEMENTS.clear();

        // when
        users.save(loaded);

        // then
        assertThat(RoleWrites.STATEMENTS).singleElement().satisfies(sql -> assertThat(sql).startsWith("insert"));
        assertThat(queries.findByEmailWithRoles(created.getEmail()).orElseThrow().getRoles())
                .containsAll(created.getRoles())
                .contains(new UserRole(RoleEnum.ADMIN, grantedAt))
                .hasSize(2);
    }

    @Test
    @DisplayName("DB 는 같은 역할의 중복과 허용하지 않은 역할 이름을 거절한다")
    void database_rejectsDuplicateAndUnknownRole() {
        // given
        User created = commands.signUpLocal(new SignUpLocalCommand("check@example.com", "check", "password"));
        String insert = "INSERT INTO `user`.`user_role` (user_id, role, granted_at) VALUES (" + created.getId() + ", '%s', NOW(3))";

        // when & then
        assertThatThrownBy(() -> execute(insert.formatted("USER"))).hasMessageContaining("Duplicate entry");
        for (String unknown : List.of("MANAGER", "admin", "ADMIN ", "")) {
            assertThatThrownBy(() -> execute(insert.formatted(unknown))).hasMessageContaining("ck_user_role_role");
        }
    }

    private long storedGrantedAtMillis(User user) throws SQLException {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT CAST(UNIX_TIMESTAMP(granted_at) * 1000 AS SIGNED) FROM `user`.`user_role` WHERE user_id = " + user.getId())) {
            assertThat(rows.next()).isTrue();
            return rows.getLong(1);
        }
    }

    private void execute(String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        }
    }

    public static class RoleWrites implements StatementInspector {

        private static final List<String> STATEMENTS = new CopyOnWriteArrayList<>();

        @Override
        public String inspect(String sql) {
            String normalized = sql.replaceAll("(?s)/\\*.*?\\*/", "").strip().toLowerCase();
            if (!normalized.startsWith("select") && normalized.contains("user_role")) {
                STATEMENTS.add(normalized);
            }
            return sql;
        }
    }
}
