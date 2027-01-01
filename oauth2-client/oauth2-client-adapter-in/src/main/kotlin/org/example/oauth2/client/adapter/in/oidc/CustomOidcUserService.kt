package org.example.oauth2.client.adapter.`in`.oidc

import org.example.oauth2.client.adapter.`in`.oidc.profile.OidcProviderProfileResolver
import org.example.oauth2.client.user.port.`in`.UserSignInUseCase
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService
import org.springframework.security.oauth2.core.oidc.user.OidcUser
import org.springframework.stereotype.Service

@Service
class CustomOidcUserService(
    private val delegate: OidcUserService,
    private val profileResolver: OidcProviderProfileResolver,
    private val userSignInUseCase: UserSignInUseCase,
) : OAuth2UserService<OidcUserRequest, OidcUser> {

    override fun loadUser(userRequest: OidcUserRequest): OidcUser {
        val oidcUser = delegate.loadUser(userRequest)
        val clientRegistrationId = userRequest.clientRegistration.registrationId
        val command = profileResolver.resolve(clientRegistrationId, userRequest.idToken, oidcUser)
        val user = userSignInUseCase.findOrSignUp(command)

        return CustomOidcUser(
            delegate = oidcUser,
            userId = user.id,
            sub = user.sub,
            email = user.email,
            nickname = user.nickname,
            clientRegistrationId = clientRegistrationId,
            createdAt = requireNotNull(user.createdAt) { "createdAt must not be null" },
            authorities = UserRoleAuthorityMapper.toAuthorities(user.roles),
        )
    }
}
