package org.example.oauth2.client.token.application.port.in;

public interface BlacklistTokenUseCase {

    Boolean register(String accessToken);
}
