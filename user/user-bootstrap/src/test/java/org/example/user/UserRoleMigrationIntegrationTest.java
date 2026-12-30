package org.example.user;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.init.ScriptException;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.testcontainers.containers.MySQLContainer;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 옛 스키마에 데이터를 넣고 sql/migration 스크립트를 그대로 실행한다. 이미지는 운영과 같은 8.4 다. */
class UserRoleMigrationIntegrationTest {

    private static final String LEGACY_ROLES = """
            SELECT ur.user_id, r.name AS role, CAST(ur.created_at AS CHAR) AS granted_at
            FROM `user`.`user_role` ur JOIN `user`.`role` r ON r.id = ur.role_id
            ORDER BY ur.user_id, r.name
            """;
    private static final String ROLES = """
            SELECT user_id, role, CAST(granted_at AS CHAR) AS granted_at
            FROM `user`.`user_role` ORDER BY user_id, role
            """;

    private static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4")
            .withDatabaseName("user")
            .withUsername("root")
            .withPassword("rootpass");

    private static SingleConnectionDataSource dataSource;
    private static JdbcTemplate jdbc;

    @BeforeAll
    static void start() {
        MYSQL.start();
        dataSource = new SingleConnectionDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword(), true);
        jdbc = new JdbcTemplate(dataSource);
    }

    @AfterAll
    static void stop() {
        dataSource.destroy();
        MYSQL.stop();
    }

    @BeforeEach
    void setUp() {
        jdbc.execute("DROP DATABASE `user`");
        jdbc.execute("CREATE DATABASE `user`");
        run("sql/legacy-user-role-schema.sql");
        jdbc.update("INSERT INTO `user`.`role` (name) VALUES ('ADMIN')");
        for (int id = 1; id <= 3; id++) {
            insertUser(id);
        }
        insertLegacyRole(11, 1, "USER", "2026-01-01 00:00:00.123");
        insertLegacyRole(12, 1, "ADMIN", "2026-02-01 00:00:00.456");
        insertLegacyRole(13, 2, "USER", "2026-03-01 00:00:00.789");
    }

    @Test
    @DisplayName("이전 전후로 회원별 역할과 부여 시각이 같고, 테이블 구조는 새로 설치한 schema.sql 과 같다")
    void migrate_keepsRolesAndGrantedAt() {
        // given
        List<?> before = jdbc.queryForList(LEGACY_ROLES);

        // when
        run("sql/migration/user-role-1-migrate.sql");
        run("sql/schema.sql");

        // then
        assertThat(jdbc.queryForList(ROLES)).hasSize(3).isEqualTo(before);
        String migrated = createStatement();
        run("sql/migration/user-role-2-drop-legacy.sql");
        assertThat(tables()).containsExactlyInAnyOrder("user", "user_role");
        assertThat(jdbc.queryForList(ROLES)).isEqualTo(before);

        jdbc.execute("DROP TABLE `user`.`user_role`");
        run("sql/schema.sql");
        assertThat(migrated).isEqualTo(createStatement());
    }

    @Test
    @DisplayName("옮길 수 없는 역할이나 비어 있는 부여 시각이 있으면 멈추고, 고친 뒤 다시 실행할 수 있다")
    void migrate_stopsBeforeSwitchWhenDataIsInvalid() {
        // given
        jdbc.update("INSERT INTO `user`.`role` (name) VALUES ('MANAGER')");
        insertLegacyRole(14, 3, "MANAGER", "2026-04-01 00:00:00.000");
        List<?> before = jdbc.queryForList(LEGACY_ROLES);

        // when & then
        assertThatThrownBy(() -> run("sql/migration/user-role-1-migrate.sql")).isInstanceOf(ScriptException.class);
        assertThat(jdbc.queryForList(LEGACY_ROLES)).isEqualTo(before);

        jdbc.update("UPDATE `user`.`user_role` SET role_id = (SELECT id FROM `user`.`role` WHERE name = 'USER'), created_at = NULL WHERE id = 14");
        assertThatThrownBy(() -> run("sql/migration/user-role-1-migrate.sql")).isInstanceOf(ScriptException.class);

        jdbc.update("UPDATE `user`.`user_role` SET created_at = '2026-04-01 00:00:00.000' WHERE id = 14");
        run("sql/migration/user-role-1-migrate.sql");
        assertThat(jdbc.queryForList(ROLES)).hasSize(4);
    }

    @Test
    @DisplayName("이전을 두 번 실행하거나 이전 전에 옛 테이블 삭제를 실행하면 데이터를 건드리지 않고 멈춘다")
    void scripts_stopWhenRunOutOfOrder() {
        // given
        List<?> before = jdbc.queryForList(LEGACY_ROLES);

        // when & then
        assertThatThrownBy(() -> run("sql/migration/user-role-2-drop-legacy.sql")).isInstanceOf(ScriptException.class);
        assertThat(jdbc.queryForList(LEGACY_ROLES)).isEqualTo(before);

        run("sql/migration/user-role-1-migrate.sql");
        assertThatThrownBy(() -> run("sql/migration/user-role-1-migrate.sql")).isInstanceOf(ScriptException.class);
        assertThat(jdbc.queryForList(ROLES)).isEqualTo(before);
    }

    @Test
    @DisplayName("되돌리면 옛 구조로 돌아가고 전환 뒤 가입한 회원의 역할도 남으며, 다시 이전할 수 있다")
    void rollback_keepsRolesGrantedAfterSwitch() {
        // given
        run("sql/migration/user-role-1-migrate.sql");
        insertUser(4);
        jdbc.update("INSERT INTO `user`.`user_role` (user_id, role, granted_at) VALUES (4, 'USER', '2026-05-01 00:00:00.321')");
        List<?> before = jdbc.queryForList(ROLES);

        // when
        run("sql/migration/user-role-rollback.sql");

        // then
        assertThat(jdbc.queryForList(LEGACY_ROLES)).hasSize(4).isEqualTo(before);
        run("sql/migration/user-role-1-migrate.sql");
        assertThat(jdbc.queryForList(ROLES)).isEqualTo(before);
    }

    private static void run(String script) {
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource(script));
            return null;
        });
    }

    private static void insertUser(int id) {
        jdbc.update("INSERT INTO `user`.`user` (id, public_id, email) VALUES (?, UUID_TO_BIN(UUID()), ?)", id, "user" + id + "@example.com");
    }

    private static void insertLegacyRole(int id, int userId, String role, String createdAt) {
        jdbc.update("""
                INSERT INTO `user`.`user_role` (id, user_id, role_id, created_at)
                SELECT ?, ?, r.id, ? FROM `user`.`role` r WHERE r.name = ?
                """, id, userId, createdAt, role);
    }

    private static List<String> tables() {
        return jdbc.queryForList("SELECT table_name FROM information_schema.tables WHERE table_schema = 'user'", String.class);
    }

    private static String createStatement() {
        return jdbc.queryForObject("SHOW CREATE TABLE `user`.`user_role`", (row, index) -> row.getString(2));
    }
}
