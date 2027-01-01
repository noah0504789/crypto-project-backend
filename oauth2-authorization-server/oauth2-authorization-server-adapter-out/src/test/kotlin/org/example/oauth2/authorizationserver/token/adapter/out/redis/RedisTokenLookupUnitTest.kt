package org.example.oauth2.authorizationserver.token.adapter.out.redis

import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import org.assertj.core.api.Assertions.assertThat
import org.example.common.enums.RedisKey
import org.example.common.properties.JwtProperties
import org.example.common.redis.operation.StringRedisHashOperations
import org.example.oauth2.authorizationserver.infra.redis.RedisSetRegistry
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.BDDMockito.then
import org.mockito.Mockito.mock
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.ValueOperations
import org.springframework.data.redis.support.collections.RedisSet
import java.time.Duration

@Suppress("UNCHECKED_CAST")
class RedisTokenLookupUnitTest {

    private val template = mock(StringRedisTemplate::class.java)
    private val hash = mock(StringRedisHashOperations::class.java)
    private val properties = JwtProperties("key", 1, "iss", "jwks", "sign", 7_200_000L, 604_800_000L, 1, 1)
    private val accessTokenAdapter = RedisAccessTokenAdapter(hash, template, properties)

    @Test
    @DisplayName("access token 조회는 정해진 키로 찾고 없으면 null을 돌려준다")
    fun findAccessToken() {
        val values = mock(ValueOperations::class.java) as ValueOperations<String, String>
        given(template.opsForValue()).willReturn(values)
        given(values.get(RedisKey.ACCESS_TOKEN.keyFor("reg", "user"))).willReturn("at")

        assertThat(accessTokenAdapter.findValue("reg", "user")).isEqualTo("at")
        assertThat(accessTokenAdapter.findValue("reg", "other")).isNull()
    }

    @Test
    @DisplayName("access token 클레임은 토큰별 해시에서 읽는다")
    fun findClaims() {
        val key = RedisKey.ACCESS_CLAIMS.keyFor("at")
        given(hash.find(key)).willReturn(mapOf("sub" to "user"))
        given(hash.hasEntries(key)).willReturn(true)
        given(template.hasKey("token-key")).willReturn(true)

        assertThat(accessTokenAdapter.findClaims("at")).isEqualTo(mapOf("sub" to "user"))
        assertThat(accessTokenAdapter.existsByToken("at")).isTrue()
        assertThat(accessTokenAdapter.existsByToken("other")).isFalse()
        assertThat(accessTokenAdapter.existsByTokenKey("token-key")).isTrue()
    }

    @Test
    @DisplayName("클레임을 이름, 값 순서로 펼치고 만료 시간은 설정을 따른다")
    fun flattenAndTtl() {
        assertThat(accessTokenAdapter.getClaimFlattenMap(linkedMapOf("sub" to "user", "iat" to "1")))
            .containsExactly("sub", "user", "iat", "1")
        assertThat(accessTokenAdapter.getTTL()).isEqualTo(Duration.ofHours(2))
    }

    @Test
    @DisplayName("블랙리스트는 정해진 키의 집합 하나로 등록하고 조회한다")
    fun blacklist() {
        val set = mock(RedisSet::class.java) as RedisSet<String>
        val cache: Cache<String, RedisSet<String>> = Caffeine.newBuilder().build()
        cache.put(RedisKey.BLACKLIST_TOKEN_SET.keyFor(), set)
        given(set.contains("at")).willReturn(true)
        val sut = RedisBlacklistTokenAdapter(RedisSetRegistry(template, cache)).apply { init() }

        sut.register("at")

        then(set).should().add("at")
        assertThat(sut.existsByAccessToken("at")).isTrue()
        assertThat(sut.existsByAccessToken("other")).isFalse()
    }
}
