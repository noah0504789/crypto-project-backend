package adapter;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import com.google.protobuf.Timestamp;
import org.example.grpc.user.GrpcFindByEmailResponse;
import org.example.grpc.user.GrpcUser;
import org.example.oauth2.authorizationserver.user.adapter.out.grpc.GrpcUserQueryAdapter;
import org.example.oauth2.authorizationserver.user.application.service.result.UserAuthorityResult;
import org.example.user.client.UserClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

@ExtendWith(MockitoExtension.class)
class GrpcUserQueryAdapterUnitTest {

    private static final String EMAIL = "user@test.com";

    @Mock
    private UserClient userClient;

    private GrpcUserQueryAdapter sut;

    @BeforeEach
    void setUp() {
        sut = new GrpcUserQueryAdapter(userClient);
    }

    @Test
    @DisplayName("회원 응답에서 ID와 권한만 꺼낸다")
    void findByEmail_extractsIdAndRoles() {
        // given
        GrpcUser user = GrpcUser.newBuilder()
                .setId("user-id")
                .setSub("sub")
                .setNickname("nickname")
                .setEmail(EMAIL)
                .addAllRoles(List.of("ROLE_USER", "ROLE_ADMIN"))
                .setCreatedAt(Timestamp.newBuilder().setSeconds(1_757_000_000L))
                .build();
        given(userClient.findByEmail(EMAIL))
                .willReturn(CompletableFuture.completedFuture(GrpcFindByEmailResponse.newBuilder().setUser(user).build()));

        // when
        Optional<UserAuthorityResult> result = sut.findByEmail(EMAIL);

        // then
        assertThat(result).contains(new UserAuthorityResult("user-id", List.of("ROLE_USER", "ROLE_ADMIN")));
    }

    @Test
    @DisplayName("회원이 없으면 빈 결과를 돌려준다")
    void findByEmail_returnsEmptyWhenUserNotFound() {
        // given
        given(userClient.findByEmail(EMAIL))
                .willReturn(CompletableFuture.completedFuture(GrpcFindByEmailResponse.getDefaultInstance()));

        // when
        Optional<UserAuthorityResult> result = sut.findByEmail(EMAIL);

        // then
        assertThat(result).isEmpty();
    }
}
