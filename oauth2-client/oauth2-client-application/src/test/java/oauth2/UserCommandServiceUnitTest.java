package oauth2;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.example.oauth2.client.user.application.service.UserCommandService;
import org.example.oauth2.client.user.application.service.command.UserSignInCommand;
import org.example.oauth2.client.user.application.service.result.UserAccountResult;
import org.example.oauth2.client.user.port.out.UserPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

@ExtendWith(MockitoExtension.class)
class UserCommandServiceUnitTest {

    private static final String PROVIDER_SUB = "provider-sub";
    private static final String EMAIL = "user@test.com";
    private static final String NICKNAME = "테스트유저";

    @Mock
    private UserPort userPort;

    private UserCommandService sut;

    @BeforeEach
    void setUp() {
        sut = new UserCommandService(userPort);
    }

    @Test
    @DisplayName("기존 회원이면 회원가입하지 않고 조회한 회원을 반환한다")
    void findOrSignUp_shouldReturnExistingUser() {
        // given
        UserAccountResult user = user();
        given(userPort.findByEmail(EMAIL)).willReturn(Optional.of(user));

        // when
        UserAccountResult result = sut.findOrSignUp(new UserSignInCommand(PROVIDER_SUB, EMAIL, NICKNAME));

        // then
        assertThat(result).isEqualTo(user);
        then(userPort).should(never()).signUpOauth2(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("신규 회원이면 provider sub·이메일·닉네임으로 OAuth2 회원가입한다")
    void findOrSignUp_shouldSignUp_whenUserDoesNotExist() {
        // given
        UserAccountResult user = user();
        given(userPort.findByEmail(EMAIL)).willReturn(Optional.empty());
        given(userPort.signUpOauth2(PROVIDER_SUB, EMAIL, NICKNAME)).willReturn(user);

        // when
        UserAccountResult result = sut.findOrSignUp(new UserSignInCommand(PROVIDER_SUB, EMAIL, NICKNAME));

        // then
        assertThat(result).isEqualTo(user);
        then(userPort).should().signUpOauth2(PROVIDER_SUB, EMAIL, NICKNAME);
    }

    private UserAccountResult user() {
        return new UserAccountResult("internal-user-id", PROVIDER_SUB, NICKNAME, EMAIL, List.of("ROLE_USER"), LocalDateTime.now());
    }
}
