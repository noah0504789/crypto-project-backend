package org.example.oauth2.client.adapter.in.web;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.example.common.enums.AuthTokenKey;
import org.example.common.properties.JwtProperties;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.Arrays;

@Component
@RequiredArgsConstructor
public class RefreshTokenCookies {

    private final JwtProperties jwtProperties;

    public String extractRefreshToken(HttpServletRequest request) {
        if (request == null || request.getCookies() == null) {
            return null;
        }

        return Arrays.stream(request.getCookies())
                .filter(cookie -> AuthTokenKey.REFRESH_TOKEN_COOKIE.value().equals(cookie.getName()))
                .map(Cookie::getValue)
                .filter(StringUtils::hasText)
                .findFirst()
                .orElse(null);
    }

    public ResponseCookie getResponseCookie(String refreshToken) {
        return ResponseCookie.from(AuthTokenKey.REFRESH_TOKEN_COOKIE.value(), refreshToken)
                .httpOnly(true)
                .secure(true)
                .sameSite("None")
                .maxAge(Duration.ofMillis(jwtProperties.refreshTokenExpirationMs()))
                .path("/")
                .build();
    }

    public ResponseCookie deleteResponseCookie(String refreshToken) {
        return ResponseCookie.from(AuthTokenKey.REFRESH_TOKEN_COOKIE.value(), refreshToken == null ? "" : refreshToken)
                .httpOnly(true)
                .secure(true)
                .sameSite("None")
                .maxAge(0)
                .path("/")
                .build();
    }
}
