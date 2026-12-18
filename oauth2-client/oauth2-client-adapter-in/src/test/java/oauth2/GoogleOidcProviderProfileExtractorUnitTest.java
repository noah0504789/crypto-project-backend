package oauth2;

import org.example.oauth2.client.adapter.in.oidc.profile.extractor.GoogleOidcProviderProfileExtractor;
import org.example.oauth2.client.user.application.service.command.UserSignInCommand;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class GoogleOidcProviderProfileExtractorUnitTest {

    private final GoogleOidcProviderProfileExtractor sut = new GoogleOidcProviderProfileExtractor();

    @Test
    @DisplayName("google 등록 ID만 지원한다")
    void supports_shouldMatchRegistrationId() {
        assertThat(sut.supports("google")).isTrue();
        assertThat(sut.supports("kakao")).isFalse();
    }

    @Test
    @DisplayName("Google의 닉네임 후보를 name보다 우선한다")
    void extract_shouldPreferProviderNicknameClaim() {
        // given
        OidcIdToken idToken = mock(OidcIdToken.class);
        OidcUser oidcUser = mock(OidcUser.class);
        given(idToken.getSubject()).willReturn("google-sub");
        given(idToken.getEmail()).willReturn("user@test.com");
        given(oidcUser.getFullName()).willReturn("제공자 닉네임");
        given(oidcUser.getClaimAsString("name")).willReturn("공통 이름");

        // when
        UserSignInCommand result = sut.extract(idToken, oidcUser);

        // then
        assertThat(result.nickname()).isEqualTo("제공자 닉네임");
    }
}
