package org.example.oauth2.client.adapter.`in`.oidc

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.oauth2.core.oidc.OidcIdToken
import org.springframework.security.oauth2.core.oidc.OidcUserInfo
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser
import java.time.Instant
import java.time.LocalDateTime

class CustomOidcUserUnitTest {

    private val createdAt = LocalDateTime.of(2026, 1, 1, 10, 0)
    private val idToken =
        OidcIdToken("id-token", Instant.EPOCH, Instant.MAX, mapOf<String, Any>("sub" to "provider-sub", "locale" to "ko"))
    private val userInfo = OidcUserInfo(mapOf<String, Any>("email" to "provider@test.com", "picture" to "image"))
    private val authority = SimpleGrantedAuthority("ROLE_USER")
    private val user = CustomOidcUser(
        DefaultOidcUser(listOf(), idToken, userInfo),
        "user-id",
        "user-sub",
        "user@test.com",
        "닉네임",
        "google",
        createdAt,
        listOf(authority),
    )

    @Test
    @DisplayName("제공자 정보 위에 우리 회원 정보를 덮어쓴다")
    fun mergesAttributes() {
        assertThat(user.attributes)
            .containsEntry("id", "user-id")
            .containsEntry("userId", "user-id")
            .containsEntry("sub", "user-sub")
            .containsEntry("email", "user@test.com")
            .containsEntry("nickname", "닉네임")
            .containsEntry("clientRegistrationId", "google")
            .containsEntry("createdAt", createdAt)
            .containsEntry("locale", "ko")
            .containsEntry("picture", "image")
        assertThat(user.claims).isEqualTo(user.attributes)
    }

    @Test
    @DisplayName("이름은 토큰 저장과 삭제의 기준인 이메일이고, 토큰 정보는 제공자 것을 그대로 준다")
    fun exposesPrincipal() {
        assertThat(user.name).isEqualTo("user@test.com")
        assertThat(user.subject).isEqualTo("user-sub")
        assertThat(user.idToken).isSameAs(idToken)
        assertThat(user.userInfo).isSameAs(userInfo)
        assertThat(user.authorities).isEqualTo(listOf(authority))
    }
}
