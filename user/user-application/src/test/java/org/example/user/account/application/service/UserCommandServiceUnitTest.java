package org.example.user.account.application.service;

import org.example.common.time.Clock;
import org.example.user.account.application.port.out.UserPersistencePort;
import org.example.user.account.application.service.command.SignUpLocalCommand;
import org.example.user.account.application.service.command.SignUpOauth2Command;
import org.example.user.account.application.service.command.UpdateProfileCommand;
import org.example.user.account.application.exception.UserNotFoundException;
import org.example.user.account.domain.exception.UserAccessDeniedException;
import org.example.user.account.domain.model.User;
import org.example.user.role.domain.model.RoleEnum;
import org.example.user.role.domain.model.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class UserCommandServiceUnitTest {

    @Mock
    private UserPersistencePort userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private Clock clock;

    private UserCommandService sut;

    private static final UUID PUBLIC_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private static final String EMAIL = "test@example.com";
    private static final String NICKNAME = "nickname";
    private static final String NEW_NICKNAME = "newNickname";
    private static final String PASSWORD = "raw-password";
    private static final String ENCODED_PASSWORD = "encoded-password";
    private static final String SUB = "oauth2-sub";
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00.123456789Z");
    private static final Instant GRANTED_AT = Instant.parse("2026-01-01T00:00:00.123Z");

    @BeforeEach
    void setUp() {
        sut = new UserCommandService(userRepository, passwordEncoder, clock);
    }

    @Nested
    @DisplayName("updateProfile")
    class UpdateProfileTest {

        @Test
        @DisplayName("publicId로 유저를 조회한 뒤 닉네임을 수정하고 저장한다")
        void updateProfile_should_update_nickname_and_save_user() {
            // given
            User user = mock(User.class);

            UpdateProfileCommand command = new UpdateProfileCommand(
                    PUBLIC_ID,
                    NEW_NICKNAME
            );

            given(userRepository.findByPublicId(PUBLIC_ID))
                    .willReturn(Optional.of(user));

            // when
            sut.updateProfile(command);

            // then
            InOrder inOrder = inOrder(userRepository, user);

            inOrder.verify(userRepository).findByPublicId(PUBLIC_ID);
            inOrder.verify(user).validateOwner(PUBLIC_ID);
            inOrder.verify(user).updateNickname(NEW_NICKNAME);
            inOrder.verify(userRepository).updateProfile(user);
        }

        @Test
        @DisplayName("소유자가 아니면 UserAccessDeniedException을 던지고 닉네임을 수정하거나 저장하지 않는다")
        void updateProfile_should_throw_when_actor_is_not_owner() {
            // given
            User user = mock(User.class);

            UpdateProfileCommand command = new UpdateProfileCommand(
                    PUBLIC_ID,
                    NEW_NICKNAME
            );

            given(userRepository.findByPublicId(PUBLIC_ID))
                    .willReturn(Optional.of(user));
            doThrow(new UserAccessDeniedException(PUBLIC_ID, PUBLIC_ID))
                    .when(user).validateOwner(PUBLIC_ID);

            // when & then
            assertThatThrownBy(() -> sut.updateProfile(command))
                    .isInstanceOf(UserAccessDeniedException.class);

            verify(user, never()).updateNickname(anyString());
            verify(userRepository, never()).updateProfile(any());
        }

        @Test
        @DisplayName("publicId에 해당하는 유저가 없으면 UserNotFoundException을 던진다")
        void updateProfile_should_throw_exception_when_user_not_found() {
            // given
            UpdateProfileCommand command = new UpdateProfileCommand(
                    PUBLIC_ID,
                    NEW_NICKNAME
            );

            given(userRepository.findByPublicId(PUBLIC_ID))
                    .willReturn(Optional.empty());

            // when & then
            assertThatThrownBy(() -> sut.updateProfile(command))
                    .isInstanceOf(UserNotFoundException.class);

            verify(userRepository).findByPublicId(PUBLIC_ID);
            verify(userRepository, never()).updateProfile(any());
        }
    }

    @Nested
    @DisplayName("signUpOauth2")
    class SignUpOauth2Test {

        @Test
        @DisplayName("기본 권한과 밀리초로 맞춘 부여 시각을 넣어 OAuth2 유저를 저장한다")
        void signUpOauth2_should_create_oauth2_user_with_default_role_and_save() {
            // given
            User savedUser = mock(User.class);
            given(clock.now()).willReturn(NOW);
            given(userRepository.existsByNickname(NICKNAME)).willReturn(false);
            given(userRepository.save(any(User.class))).willReturn(savedUser);

            // when
            User result = sut.signUpOauth2(new SignUpOauth2Command(SUB, EMAIL, NICKNAME));

            // then
            assertThat(result).isSameAs(savedUser);

            InOrder inOrder = inOrder(userRepository);
            inOrder.verify(userRepository).existsByNickname(NICKNAME);
            inOrder.verify(userRepository).save(any(User.class));

            User newUser = capturedNewUser();
            assertNewUserWithDefaultRole(newUser, NICKNAME);
            assertThat(newUser.getSub()).isEqualTo(SUB);
            assertThat(newUser.getPassword()).isNull();
        }

        @Test
        @DisplayName("OAuth2 nickname이 중복되면 사용 가능한 숫자 suffix를 붙여 저장한다")
        void signUpOauth2_should_append_numeric_suffix_when_nickname_exists() {
            // given
            User savedUser = mock(User.class);
            given(clock.now()).willReturn(NOW);
            given(userRepository.existsByNickname("noah")).willReturn(true);
            given(userRepository.existsByNickname("noah_1")).willReturn(true);
            given(userRepository.existsByNickname("noah_2")).willReturn(false);
            given(userRepository.save(any(User.class))).willReturn(savedUser);

            // when
            User result = sut.signUpOauth2(new SignUpOauth2Command(SUB, EMAIL, "noah"));

            // then
            assertThat(result).isSameAs(savedUser);

            verify(userRepository).existsByNickname("noah");
            verify(userRepository).existsByNickname("noah_1");
            verify(userRepository).existsByNickname("noah_2");
            assertNewUserWithDefaultRole(capturedNewUser(), "noah_2");
        }
    }

    @Nested
    @DisplayName("signUpLocal")
    class SignUpLocalTest {

        @Test
        @DisplayName("비밀번호를 암호화하고 기본 권한과 밀리초로 맞춘 부여 시각을 넣은 뒤 로컬 유저를 저장한다")
        void signUpLocal_should_encode_password_create_local_user_with_default_role_and_save() {
            // given
            User savedUser = mock(User.class);
            given(clock.now()).willReturn(NOW);
            given(passwordEncoder.encode(PASSWORD)).willReturn(ENCODED_PASSWORD);
            given(userRepository.save(any(User.class))).willReturn(savedUser);

            // when
            User result = sut.signUpLocal(new SignUpLocalCommand(EMAIL, NICKNAME, PASSWORD));

            // then
            assertThat(result).isSameAs(savedUser);

            User newUser = capturedNewUser();
            assertNewUserWithDefaultRole(newUser, NICKNAME);
            assertThat(newUser.getSub()).isNull();
            assertThat(newUser.getPassword()).isEqualTo(ENCODED_PASSWORD);
        }
    }

    private User capturedNewUser() {
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        return captor.getValue();
    }

    private void assertNewUserWithDefaultRole(User newUser, String nickname) {
        assertThat(newUser.getId()).isNull();
        assertThat(newUser.getPublicId()).isNotNull();
        assertThat(newUser.getEmail()).isEqualTo(EMAIL);
        assertThat(newUser.getNickname()).isEqualTo(nickname);
        assertThat(newUser.getRoles()).containsExactly(new UserRole(RoleEnum.USER, GRANTED_AT));
    }
}
