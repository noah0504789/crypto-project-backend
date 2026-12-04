package org.example.user;

import org.example.common.test.testcontainer.KafkaTestContainerInitializer;
import org.example.common.test.testcontainer.ReadWriteMysqlTestContainerInitializer;
import org.example.user.account.application.port.in.UserCommandUseCase;
import org.example.user.account.application.port.in.UserQueryUseCase;
import org.example.user.account.application.service.command.SignUpLocalCommand;
import org.example.user.account.application.service.command.SignUpOauth2Command;
import org.example.user.account.domain.model.User;
import org.example.user.role.domain.model.RoleEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;

import javax.sql.DataSource;
import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 부팅 스모크: Config Server 없이 실제 git-config-repo 설정 + Testcontainers(mysql R/W, kafka)로
 * ApplicationContext(JPA/gRPC 서버 포함)가 부팅되는지 검증한다. 스키마는 Hibernate가 생성한다.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                // imported user-service.yml(mode:always)을 이기려면 최상위 우선순위 프로퍼티로 덮는다.
                "spring.sql.init.mode=never",
                "spring.jpa.hibernate.ddl-auto=create-drop"
        })
@ContextConfiguration(initializers = {
        ReadWriteMysqlTestContainerInitializer.class,
        KafkaTestContainerInitializer.class
})
class BootSmokeTest {

    @Autowired
    private UserCommandUseCase commands;

    @Autowired
    private UserQueryUseCase queries;

    @Autowired
    private DataSource dataSource;

    @Test
    @DisplayName("ApplicationContext가 정상 부팅된다")
    void contextLoads() {
    }

    @Test
    @DisplayName("로컬·OAuth2 가입 역할을 DB에 저장하고 이메일 fetch join으로 복원한다")
    void signUp_shouldPersistAndLoadDefaultRole() throws SQLException {
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            statement.executeUpdate("INSERT INTO `role` (name) VALUES ('USER')");
        }

        User local = commands.signUpLocal(new SignUpLocalCommand("local@example.com", "local-user", "password"));
        User oauth2 = commands.signUpOauth2(new SignUpOauth2Command("provider-sub", "oauth2@example.com", "oauth2-user"));

        assertDefaultRoleWasPersisted(local);
        assertDefaultRoleWasPersisted(oauth2);
    }

    private void assertDefaultRoleWasPersisted(User created) {
        User loaded = queries.findByEmailWithRoles(created.getEmail()).orElseThrow();

        assertThat(loaded.getPublicId()).isEqualTo(created.getPublicId());
        assertThat(loaded.getRoles()).containsExactly(RoleEnum.USER);
        assertThat(loaded.getRoleNames()).containsExactly("ROLE_USER");
    }
}
