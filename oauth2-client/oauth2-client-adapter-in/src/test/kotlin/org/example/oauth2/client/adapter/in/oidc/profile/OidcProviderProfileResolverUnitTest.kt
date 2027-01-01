package org.example.oauth2.client.adapter.`in`.oidc.profile

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.example.oauth2.client.adapter.`in`.oidc.profile.extractor.GoogleOidcProviderProfileExtractor
import org.example.oauth2.client.adapter.`in`.oidc.profile.extractor.KakaoOidcProviderProfileExtractor
import org.example.oauth2.client.user.application.service.command.UserSignInCommand
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.security.oauth2.core.OAuth2AuthenticationException
import org.springframework.security.oauth2.core.oidc.OidcIdToken
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser
import java.time.Instant

class OidcProviderProfileResolverUnitTest {

    private val resolver =
        OidcProviderProfileResolver(listOf(GoogleOidcProviderProfileExtractor(), KakaoOidcProviderProfileExtractor()))
    private val idToken = OidcIdToken(
        "id-token",
        Instant.EPOCH,
        Instant.MAX,
        mapOf<String, Any>("sub" to "sub-1", "email" to "user@test.com", "name" to "구글 이름", "nickname" to "카카오 이름"),
    )
    private val oidcUser = DefaultOidcUser(listOf(), idToken)

    @Test
    @DisplayName("제공자에 맞는 해석기로 프로필을 읽는다")
    fun picksExtractor() {
        assertThat(resolver.resolve("google", idToken, oidcUser))
            .isEqualTo(UserSignInCommand("sub-1", "user@test.com", "구글 이름"))
        assertThat(resolver.resolve("kakao", idToken, oidcUser))
            .isEqualTo(UserSignInCommand("sub-1", "user@test.com", "카카오 이름"))
    }

    @Test
    @DisplayName("모르는 제공자는 unsupported_provider 오류다")
    fun rejectsUnknownProvider() {
        assertThatThrownBy { resolver.resolve("naver", idToken, oidcUser) }
            .isInstanceOfSatisfying(OAuth2AuthenticationException::class.java) {
                assertThat(it.error.errorCode).isEqualTo("unsupported_provider")
                assertThat(it.message).isEqualTo("Unsupported OIDC provider: naver")
            }
    }
}
