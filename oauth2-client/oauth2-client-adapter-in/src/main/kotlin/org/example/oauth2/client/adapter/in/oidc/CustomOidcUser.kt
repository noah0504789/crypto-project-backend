package org.example.oauth2.client.adapter.`in`.oidc

import org.springframework.security.core.GrantedAuthority
import org.springframework.security.oauth2.core.oidc.OidcIdToken
import org.springframework.security.oauth2.core.oidc.OidcUserInfo
import org.springframework.security.oauth2.core.oidc.user.OidcUser
import java.time.LocalDateTime

data class CustomOidcUser(
    private val delegate: OidcUser,
    private val userId: String,
    private val sub: String,
    private val email: String,
    private val nickname: String,
    private val clientRegistrationId: String,
    private val createdAt: LocalDateTime,
    private val authorities: Collection<GrantedAuthority>,
) : OidcUser {

    private val attributes: Map<String, Any> = delegate.attributes + mapOf(
        "id" to userId,
        "userId" to userId,
        "sub" to sub,
        "email" to email,
        "nickname" to nickname,
        "clientRegistrationId" to clientRegistrationId,
        "createdAt" to createdAt,
    )

    override fun getClaims(): Map<String, Any> = attributes

    override fun getUserInfo(): OidcUserInfo? = delegate.userInfo

    override fun getIdToken(): OidcIdToken = delegate.idToken

    override fun getAttributes(): Map<String, Any> = attributes

    override fun getAuthorities(): Collection<GrantedAuthority> = authorities

    /**
     * Spring Security principalName.
     *
     * OAuth2AuthorizedClientService 저장/삭제 기준으로 사용될 수 있으므로
     * 로그아웃 기준과 동일하게 email을 반환한다.
     */
    override fun getName(): String = email
}
