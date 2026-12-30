package org.example.user.account.application.service;

import lombok.RequiredArgsConstructor;
import org.example.common.time.Clock;
import org.example.user.account.application.port.in.UserCommandUseCase;
import org.example.user.account.application.port.out.UserPersistencePort;
import org.example.user.account.application.service.command.SignUpLocalCommand;
import org.example.user.account.application.service.command.SignUpOauth2Command;
import org.example.user.account.application.service.command.UpdateProfileCommand;
import org.example.user.account.application.exception.UserNotFoundException;
import org.example.user.account.domain.model.User;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserCommandService implements UserCommandUseCase {

    private static final String OAUTH2_NICKNAME_SUFFIX_SEPARATOR = "_";

    private final UserPersistencePort userRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    @Override
    @Transactional
    public void updateProfile(UpdateProfileCommand command) {
        UUID publicId = command.publicId();
        User user = userRepository.findByPublicId(publicId)
                .orElseThrow(() -> new UserNotFoundException(publicId));

        user.validateOwner(publicId);

        user.updateNickname(command.nickname());

        userRepository.updateProfile(user);
    }

    @Override
    @Transactional
    public User signUpOauth2(SignUpOauth2Command command) {
        String nickname = resolveAvailableOauth2Nickname(command.nickname());

        User newUser = User.ofOAuth2(
                command.sub(),
                command.email(),
                nickname
        );

        newUser.addRole(User.getDefaultRole(), grantedAt());

        return userRepository.save(newUser);
    }

    @Override
    @Transactional
    public User signUpLocal(SignUpLocalCommand command) {
        String encodedPassword = passwordEncoder.encode(command.password());

        User newUser = User.ofLocal(
                command.email(),
                command.nickname(),
                encodedPassword
        );

        newUser.addRole(User.getDefaultRole(), grantedAt());

        return userRepository.save(newUser);
    }

    /** DB 정밀도(밀리초)에 맞춰야 저장 직후의 값과 다시 읽은 값이 같다. */
    private Instant grantedAt() {
        return clock.now().truncatedTo(ChronoUnit.MILLIS);
    }

    private String resolveAvailableOauth2Nickname(String nickname) {
        if (!userRepository.existsByNickname(nickname)) {
            return nickname;
        }

        int suffix = 1;

        while (true) {
            String candidate = nickname + OAUTH2_NICKNAME_SUFFIX_SEPARATOR + suffix;

            if (!userRepository.existsByNickname(candidate)) {
                return candidate;
            }

            suffix++;
        }
    }
}
