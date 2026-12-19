package oauth2.token;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import org.example.oauth2.authorizationserver.token.application.port.out.AccessTokenPort;
import org.example.oauth2.authorizationserver.token.application.port.out.BlacklistTokenPort;
import org.example.oauth2.authorizationserver.token.application.port.out.RefreshTokenPort;
import org.example.oauth2.authorizationserver.token.application.service.TokenQueryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TokenQueryServiceUnitTest {

    private static final String REGISTRATION_ID = "my-authorization-server";
    private static final String EMAIL = "user@test.com";

    @Mock
    private AccessTokenPort accessTokenPort;

    @Mock
    private RefreshTokenPort refreshTokenPort;

    @Mock
    private BlacklistTokenPort blacklistTokenPort;

    private TokenQueryService sut;

    @BeforeEach
    void setUp() {
        sut = new TokenQueryService(accessTokenPort, refreshTokenPort, blacklistTokenPort);
    }

    @Test
    @DisplayName("access 토큰을 client와 사용자로 조회한다")
    void findAccessToken_shouldReturnStoredValue() {
        // given
        given(accessTokenPort.findValue(REGISTRATION_ID, EMAIL)).willReturn("access-token");

        // when
        String result = sut.findAccessToken(REGISTRATION_ID, EMAIL);

        // then
        assertThat(result).isEqualTo("access-token");
    }

    @Test
    @DisplayName("refresh 토큰을 client와 사용자로 조회한다")
    void findRefreshToken_shouldReturnStoredValue() {
        // given
        given(refreshTokenPort.findValue(REGISTRATION_ID, EMAIL)).willReturn("refresh-token");

        // when
        String result = sut.findRefreshToken(REGISTRATION_ID, EMAIL);

        // then
        assertThat(result).isEqualTo("refresh-token");
    }

    @Test
    @DisplayName("블랙리스트에 등록된 access 토큰이면 true를 반환한다")
    void isBlacklisted_shouldReturnTrue_whenRegistered() {
        // given
        given(blacklistTokenPort.existsByAccessToken("access-token")).willReturn(true);

        // when
        boolean result = sut.isBlacklisted("access-token");

        // then
        assertThat(result).isTrue();
    }
}
