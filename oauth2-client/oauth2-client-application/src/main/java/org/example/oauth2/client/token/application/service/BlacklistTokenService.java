package org.example.oauth2.client.token.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.oauth2.client.token.application.port.in.BlacklistTokenUseCase;
import org.example.oauth2.client.token.application.port.out.AuthServerTokenPort;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class BlacklistTokenService implements BlacklistTokenUseCase {

    private final AuthServerTokenPort authServerTokenPort;

    @Override
    public Boolean register(String accessToken) {
        return authServerTokenPort.registerBlacklist(accessToken);
    }
}
