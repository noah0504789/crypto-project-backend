package org.example.oauth2.client.user.application.service;

import lombok.RequiredArgsConstructor;
import org.example.oauth2.client.user.port.out.UserPort;
import org.example.oauth2.client.user.application.service.result.UserAccountResult;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class UserQueryService {

    private final UserPort userPort;

    public Optional<UserAccountResult> findByEmail(String email) {
        return userPort.findByEmail(email);
    }
}
