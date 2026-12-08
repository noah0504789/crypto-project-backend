package controller;

import jakarta.servlet.http.Cookie;
import org.example.common.properties.JwtProperties;
import org.example.oauth2.client.adapter.in.web.RefreshTokenCookies;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseCookie;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

@ExtendWith(MockitoExtension.class)
class RefreshTokenCookiesUnitTest {

    private static final String REFRESH_TOKEN = "refresh-token";

    @Mock
    private JwtProperties jwtProperties;

    @Test
    @DisplayName("request가 null이면 refresh token 추출 결과는 null이다")
    void extractRefreshToken_shouldReturnNull_whenRequestIsNull() {
        // when
        String result = new RefreshTokenCookies(jwtProperties).extractRefreshToken(null);

        // then
        assertThat(result).isNull();
    }

    @Test
    @DisplayName("쿠키가 없으면 refresh token 추출 결과는 null이다")
    void extractRefreshToken_shouldReturnNull_whenCookiesAreNull() {
        // given
        MockHttpServletRequest request = new MockHttpServletRequest();

        // when
        String result = new RefreshTokenCookies(jwtProperties).extractRefreshToken(request);

        // then
        assertThat(result).isNull();
    }

    @Test
    @DisplayName("refreshToken 쿠키가 있으면 값을 추출한다")
    void extractRefreshToken_shouldReturnRefreshToken_whenRefreshTokenCookieExists() {
        // given
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(
                new Cookie("other", "other-value"),
                new Cookie("refreshToken", REFRESH_TOKEN)
        );

        // when
        String result = new RefreshTokenCookies(jwtProperties).extractRefreshToken(request);

        // then
        assertThat(result).isEqualTo(REFRESH_TOKEN);
    }

    @Test
    @DisplayName("refreshToken 쿠키 값이 비어 있으면 null을 반환한다")
    void extractRefreshToken_shouldReturnNull_whenRefreshTokenCookieValueIsBlank() {
        // given
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("refreshToken", " "));

        // when
        String result = new RefreshTokenCookies(jwtProperties).extractRefreshToken(request);

        // then
        assertThat(result).isNull();
    }

    @Test
    @DisplayName("refresh token 응답 쿠키를 생성한다")
    void getResponseCookie_shouldCreateRefreshTokenCookie() {
        // given
        given(jwtProperties.refreshTokenExpirationMs())
                .willReturn(604_800_000L);

        // when
        ResponseCookie cookie = new RefreshTokenCookies(jwtProperties).getResponseCookie(REFRESH_TOKEN);

        // then
        assertThat(cookie.getName()).isEqualTo("refreshToken");
        assertThat(cookie.getValue()).isEqualTo(REFRESH_TOKEN);
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.isSecure()).isTrue();
        assertThat(cookie.getSameSite()).isEqualTo("None");
        assertThat(cookie.getPath()).isEqualTo("/");
        assertThat(cookie.getMaxAge()).isEqualTo(Duration.ofMillis(604_800_000L));
    }

    @Test
    @DisplayName("refresh token 삭제 쿠키를 생성한다")
    void deleteResponseCookie_shouldCreateExpiredRefreshTokenCookie() {
        // when
        ResponseCookie cookie = new RefreshTokenCookies(jwtProperties).deleteResponseCookie(REFRESH_TOKEN);

        // then
        assertThat(cookie.getName()).isEqualTo("refreshToken");
        assertThat(cookie.getValue()).isEqualTo(REFRESH_TOKEN);
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.isSecure()).isTrue();
        assertThat(cookie.getSameSite()).isEqualTo("None");
        assertThat(cookie.getPath()).isEqualTo("/");
        assertThat(cookie.getMaxAge()).isEqualTo(Duration.ZERO);
    }

    @Test
    @DisplayName("삭제 쿠키 생성 시 refresh token이 null이면 빈 값으로 생성한다")
    void deleteResponseCookie_shouldUseEmptyValue_whenRefreshTokenIsNull() {
        // when
        ResponseCookie cookie = new RefreshTokenCookies(jwtProperties).deleteResponseCookie(null);

        // then
        assertThat(cookie.getName()).isEqualTo("refreshToken");
        assertThat(cookie.getValue()).isEqualTo("");
        assertThat(cookie.getMaxAge()).isEqualTo(Duration.ZERO);
    }

}
