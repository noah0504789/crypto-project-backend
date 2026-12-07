package org.example.oauth2.client.token.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.oauth2.client.properties.InternalAuthServerProperties;
import org.example.oauth2.client.exception.OAuth2ClientInfrastructureException;
import org.example.oauth2.client.token.application.port.in.RefreshTokenUseCase;
import org.example.oauth2.client.token.application.port.out.AuthServerTokenPort;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2RefreshTokenGrantRequest;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.core.endpoint.OAuth2AccessTokenResponse;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class RefreshTokenService implements RefreshTokenUseCase {

    private final AuthServerTokenPort authServerTokenPort;
    private final ClientRegistrationRepository clientRegistrationRepository;
    private final OAuth2AccessTokenResponseClient<OAuth2RefreshTokenGrantRequest> refreshTokenResponseClient;
    private final InternalAuthServerProperties internalAuthServerProperties;

    @Override
    public String findValue(String clientRegistrationId, String username) {
        return authServerTokenPort.findRefreshToken(clientRegistrationId, username);
    }

    @Override
    public ReissuedTokens reissue(String refreshTokenValue) {
        String clientRegistrationId = internalAuthServerProperties.clientRegistrationId();
        ClientRegistration clientRegistration = clientRegistrationRepository.findByRegistrationId(clientRegistrationId);

        if (clientRegistration == null) {
            throw new OAuth2ClientInfrastructureException(
                    "ClientRegistration not found. clientRegistrationId=" + clientRegistrationId
            );
        }

        OAuth2RefreshTokenGrantRequest grantRequest =
                new OAuth2RefreshTokenGrantRequest(
                        clientRegistration,
                        placeholderAccessTokenForRefreshGrant(),
                        new OAuth2RefreshToken(refreshTokenValue, null)
                );

        OAuth2AccessTokenResponse response = refreshTokenResponseClient.getTokenResponse(grantRequest);
        OAuth2RefreshToken refreshToken = response.getRefreshToken();
        return new ReissuedTokens(response.getAccessToken().getTokenValue(),
                refreshToken == null ? null : refreshToken.getTokenValue());
    }

    private OAuth2AccessToken placeholderAccessTokenForRefreshGrant() {
        return new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER,
                "not-used",
                null,
                null
        );
    }
}
