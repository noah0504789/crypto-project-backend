package org.example.user.account.adapter.out;

import org.example.user.account.domain.model.User;
import org.example.user.role.domain.model.RoleEnum;
import org.example.user.role.domain.model.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class JpaUserAdapterUnitTest {

    private static final Instant GRANTED_AT = Instant.parse("2026-01-01T00:00:00.123Z");

    @Mock
    private JpaUserRepository userRepository;

    private JpaUserAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new JpaUserAdapter(userRepository);
    }

    @Test
    @DisplayName("updateProfile(): 기존 JpaUser의 프로필만 변경하고 역할 관계를 재생성하지 않는다")
    void updateProfile_updatesManagedUserWithoutRecreatingRoles() {
        // given
        long userId = 1L;
        UUID publicId = UUID.randomUUID();
        User user = User.rehydrate(
                userId,
                publicId,
                null,
                "noah@test.com",
                "updated-noah",
                "encoded-password",
                Set.of(new UserRole(RoleEnum.USER, GRANTED_AT)),
                null,
                null
        );
        JpaUser managedUser = mock(JpaUser.class);

        given(userRepository.findById(userId))
                .willReturn(Optional.of(managedUser));

        // when
        adapter.updateProfile(user);

        // then
        verify(managedUser).updateProfile(user);
        then(userRepository).should(never()).saveAndFlush(any(JpaUser.class));
    }

    @Test
    @DisplayName("save(): User의 역할과 부여 시각을 저장하고 저장된 User를 반환한다")
    void save_persistsUserWithRoles() {
        // given
        RoleEnum role = RoleEnum.USER;

        User user = User.ofLocal(
                "noah@test.com",
                "noah",
                "encoded-password"
        );
        user.addRole(role, GRANTED_AT);

        given(userRepository.saveAndFlush(any(JpaUser.class)))
                .willAnswer(invocation -> invocation.getArgument(0));

        // when
        User savedUser = adapter.save(user);

        // then
        assertThat(savedUser.getEmail()).isEqualTo("noah@test.com");
        assertThat(savedUser.getNickname()).isEqualTo("noah");
        assertThat(savedUser.getPassword()).isEqualTo("encoded-password");
        assertThat(savedUser.getRoles())
                .containsExactly(new UserRole(RoleEnum.USER, GRANTED_AT));

        ArgumentCaptor<JpaUser> captor = ArgumentCaptor.forClass(JpaUser.class);

        then(userRepository).should()
                .saveAndFlush(captor.capture());

        JpaUser savedJpaUser = captor.getValue();

        assertThat(savedJpaUser.getEmail()).isEqualTo("noah@test.com");
        assertThat(savedJpaUser.getNickname()).isEqualTo("noah");
        assertThat(savedJpaUser.getPassword()).isEqualTo("encoded-password");
        assertThat(savedJpaUser.getRoles()).hasSize(1);
    }

    @Test
    @DisplayName("save(): User에 역할이 없어도 저장한다")
    void save_whenUserHasNoRoles_persistsUser() {
        // given
        User user = User.ofLocal(
                "noah@test.com",
                "noah",
                "encoded-password"
        );

        given(userRepository.saveAndFlush(any(JpaUser.class)))
                .willAnswer(invocation -> invocation.getArgument(0));

        // when
        User savedUser = adapter.save(user);

        // then
        assertThat(savedUser.getEmail()).isEqualTo("noah@test.com");
        assertThat(savedUser.getRoles()).isEmpty();

        ArgumentCaptor<JpaUser> captor = ArgumentCaptor.forClass(JpaUser.class);

        then(userRepository).should()
                .saveAndFlush(captor.capture());

        assertThat(captor.getValue().getRoles()).isEmpty();
    }
}
