package oauth2;

import org.example.oauth2.client.adapter.in.oidc.profile.extractor.AbstractOidcProviderProfileExtractor;
import org.example.oauth2.client.user.application.service.command.UserSignInCommand;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class AbstractOidcProviderProfileExtractorUnitTest {

    private static final String PROVIDER_SUB = "provider-sub";
    private static final String TOKEN_EMAIL = "token@test.com";
    private static final String USER_EMAIL = "user@test.com";

    private final AbstractOidcProviderProfileExtractor sut = new AbstractOidcProviderProfileExtractor() {
        @Override
        protected String registrationId() {
            return "test-provider";
        }

        @Override
        protected String nicknameClaim(OidcUser oidcUser) {
            return oidcUser.getClaimAsString("provider_nickname");
        }
    };

    private final OidcIdToken idToken = mock(OidcIdToken.class);
    private final OidcUser oidcUser = mock(OidcUser.class);

    @Test
    @DisplayName("ID 토큰의 sub가 없으면 missing_sub 예외를 던진다")
    void extract_shouldThrowException_whenSubMissing() {
        assertThatExceptionOfType(OAuth2AuthenticationException.class)
                .isThrownBy(() -> sut.extract(idToken, oidcUser))
                .withMessage("OIDC subject claim is missing")
                .satisfies(exception -> assertThat(exception.getError().getErrorCode()).isEqualTo("missing_sub"));
    }

    @Test
    @DisplayName("ID 토큰과 사용자 프로필에 email이 없으면 missing_email 예외를 던진다")
    void extract_shouldThrowException_whenEmailMissing() {
        given(idToken.getSubject()).willReturn(PROVIDER_SUB);

        assertThatExceptionOfType(OAuth2AuthenticationException.class)
                .isThrownBy(() -> sut.extract(idToken, oidcUser))
                .withMessage("OIDC email claim is missing")
                .satisfies(exception -> assertThat(exception.getError().getErrorCode()).isEqualTo("missing_email"));
    }

    @Test
    @DisplayName("ID 토큰의 sub와 email을 사용하고 제공자 닉네임을 우선한다")
    void extract_shouldPreferTokenEmailAndProviderNickname() {
        // given
        given(idToken.getSubject()).willReturn(PROVIDER_SUB);
        given(idToken.getEmail()).willReturn(TOKEN_EMAIL);
        given(oidcUser.getEmail()).willReturn(USER_EMAIL);
        given(oidcUser.getClaimAsString("provider_nickname")).willReturn("제공자 닉네임");
        given(oidcUser.getClaimAsString("name")).willReturn("공통 이름");

        // when
        UserSignInCommand result = sut.extract(idToken, oidcUser);

        // then
        assertThat(result).isEqualTo(new UserSignInCommand(PROVIDER_SUB, TOKEN_EMAIL, "제공자 닉네임"));
    }

    @Test
    @DisplayName("제공자 닉네임이 비어 있으면 email보다 name을 우선한다")
    void extract_shouldUseName_whenProviderNicknameBlank() {
        // given
        given(idToken.getSubject()).willReturn(PROVIDER_SUB);
        given(idToken.getEmail()).willReturn(TOKEN_EMAIL);
        given(oidcUser.getClaimAsString("provider_nickname")).willReturn(" ");
        given(oidcUser.getClaimAsString("name")).willReturn("공통 이름");

        // when
        UserSignInCommand result = sut.extract(idToken, oidcUser);

        // then
        assertThat(result.nickname()).isEqualTo("공통 이름");
    }

    @Test
    @DisplayName("토큰에 email이 없으면 사용자 email을 사용하고 name이 없으면 이를 닉네임으로 사용한다")
    void extract_shouldUseUserEmailForEmailAndNickname_whenTokenEmailAndNamesMissing() {
        // given
        given(idToken.getSubject()).willReturn(PROVIDER_SUB);
        given(oidcUser.getEmail()).willReturn(USER_EMAIL);
        given(oidcUser.getName()).willReturn("principal-name");

        // when
        UserSignInCommand result = sut.extract(idToken, oidcUser);

        // then
        assertThat(result).isEqualTo(new UserSignInCommand(PROVIDER_SUB, USER_EMAIL, USER_EMAIL));
    }
}
