package org.example.oauth2.client;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 부팅 스모크: Config Server 없이 실제 git-config-repo 설정으로 OAuth2 Client ApplicationContext가
 * 부팅되는지 검증한다. Spring Boot 는 provider 의 issuer-uri 가 있으면 기동 때 OIDC 디스커버리를 하므로,
 * issuer 를 로컬 디스커버리 서버로 바꿔 외부(Google/Kakao) 접속 없이 registration 매핑까지 검증한다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BootSmokeTest {

    private static final List<String> PROVIDERS = List.of("google", "kakao");

    private static HttpServer discoveryServer;

    @DynamicPropertySource
    static void localIssuers(DynamicPropertyRegistry registry) {
        String baseUrl = startDiscoveryServer();
        PROVIDERS.forEach(provider -> registry.add("uri.provider." + provider + ".issuer", () -> baseUrl + "/" + provider));
    }

    @AfterAll
    static void stopDiscoveryServer() {
        if (discoveryServer != null) {
            discoveryServer.stop(0);
        }
    }

    @Test
    @DisplayName("ApplicationContext가 정상 부팅된다")
    void contextLoads() {
    }

    private static String startDiscoveryServer() {
        try {
            discoveryServer = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        String baseUrl = "http://127.0.0.1:" + discoveryServer.getAddress().getPort();

        PROVIDERS.forEach(provider -> {
            String issuer = baseUrl + "/" + provider;
            byte[] body = metadata(issuer).getBytes(StandardCharsets.UTF_8);
            discoveryServer.createContext("/" + provider + "/.well-known/openid-configuration", exchange -> {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            });
        });
        discoveryServer.start();

        return baseUrl;
    }

    private static String metadata(String issuer) {
        return """
                {
                  "issuer": "%1$s",
                  "authorization_endpoint": "%1$s/authorize",
                  "token_endpoint": "%1$s/token",
                  "userinfo_endpoint": "%1$s/userinfo",
                  "jwks_uri": "%1$s/jwks",
                  "response_types_supported": ["code"],
                  "subject_types_supported": ["public"],
                  "id_token_signing_alg_values_supported": ["RS256"],
                  "scopes_supported": ["openid", "profile", "email"]
                }
                """.formatted(issuer);
    }
}
