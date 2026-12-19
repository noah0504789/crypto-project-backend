package oauth2.token;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

import java.util.Map;

import org.example.oauth2.authorizationserver.token.application.port.out.AuthorizedClientPort;
import org.example.oauth2.authorizationserver.token.application.port.out.BlacklistTokenPort;
import org.example.oauth2.authorizationserver.token.application.service.TokenCommandService;
import org.example.oauth2.authorizationserver.token.application.service.command.AuthorizedClientSaveCommand;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TokenCommandServiceUnitTest {

    private static final String REGISTRATION_ID = "my-authorization-server";
    private static final String EMAIL = "user@test.com";

    @Mock
    private BlacklistTokenPort blacklistTokenPort;

    @Mock
    private AuthorizedClientPort authorizedClientPort;

    private TokenCommandService sut;

    @BeforeEach
    void setUp() {
        sut = new TokenCommandService(blacklistTokenPort, authorizedClientPort);
    }

    @Test
    @DisplayName("access 토큰을 블랙리스트에 등록한다")
    void registerBlacklist_shouldRegisterAccessToken() {
        // when
        sut.registerBlacklist("access-token");

        // then
        then(blacklistTokenPort).should().register("access-token");
    }

    @Test
    @DisplayName("AuthorizedClient 저장 명령의 값을 그대로 저장소에 넘기고 결과를 돌려준다")
    void saveAuthorizedClient_shouldSaveCommandValues() {
        // given
        Map<String, String> claims = Map.of("sub", EMAIL);
        AuthorizedClientSaveCommand command = new AuthorizedClientSaveCommand(
                REGISTRATION_ID,
                EMAIL,
                "access-token",
                "refresh-token",
                claims
        );
        given(authorizedClientPort.save(REGISTRATION_ID, EMAIL, "access-token", "refresh-token", claims))
                .willReturn(true);

        // when
        boolean result = sut.saveAuthorizedClient(command);

        // then
        assertThat(result).isTrue();
    }

    @Test
    @DisplayName("사용자의 AuthorizedClient를 삭제하고 결과를 돌려준다")
    void removeAuthorizedClient_shouldRemoveByEmail() {
        // given
        given(authorizedClientPort.remove(EMAIL)).willReturn(true);

        // when
        boolean result = sut.removeAuthorizedClient(EMAIL);

        // then
        assertThat(result).isTrue();
    }
}
