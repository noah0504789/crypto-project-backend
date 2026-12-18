package org.example.oauth2.client.adapter.in.oidc;

import lombok.RequiredArgsConstructor;
import org.example.oauth2.client.adapter.in.oidc.profile.OidcProviderProfileResolver;
import org.example.oauth2.client.user.application.service.command.UserSignInCommand;
import org.example.oauth2.client.user.application.service.result.UserAccountResult;
import org.example.oauth2.client.user.port.in.UserSignInUseCase;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;

import java.util.Collection;

@Service
@RequiredArgsConstructor
public class CustomOidcUserService implements OAuth2UserService<OidcUserRequest, OidcUser> {

    private final OidcUserService delegate;
    private final OidcProviderProfileResolver profileResolver;
    private final UserSignInUseCase userSignInUseCase;
    private final UserRoleAuthorityMapper userRoleAuthorityMapper;

    @Override
    public OidcUser loadUser(OidcUserRequest userRequest) throws OAuth2AuthenticationException {
        OidcUser oidcUser = delegate.loadUser(userRequest);

        ClientRegistration clientRegistration = userRequest.getClientRegistration();
        String clientRegistrationId = clientRegistration.getRegistrationId();

        UserSignInCommand command = profileResolver.resolve(clientRegistrationId, userRequest.getIdToken(), oidcUser);
        UserAccountResult user = userSignInUseCase.findOrSignUp(command);

        Collection<? extends GrantedAuthority> authorities = userRoleAuthorityMapper.toAuthorities(user.roles());

        return new CustomOidcUser(
                oidcUser,
                String.valueOf(user.id()),
                user.sub(),
                user.email(),
                user.nickname(),
                clientRegistrationId,
                user.createdAt(),
                authorities
        );
    }
}
