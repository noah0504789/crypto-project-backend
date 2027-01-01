package org.example.chat.infra.config

import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import io.lettuce.core.ReadFrom
import io.lettuce.core.resource.ClientResources
import org.example.common.properties.AppRedisProperties
import org.example.common.redis.support.RedisConnectionFactorySupport
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.autoconfigure.data.redis.RedisProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Primary
import org.springframework.core.io.ClassPathResource
import org.springframework.data.redis.connection.RedisConnectionFactory
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.RedisScript
import org.springframework.data.redis.support.collections.RedisCollection
import java.time.Duration

@Configuration
class RedisConfig {

    @Bean
    fun masterRedisConnectionFactory(
        clientResources: ClientResources,
        redisProperties: RedisProperties,
        appRedisProperties: AppRedisProperties,
    ): RedisConnectionFactory = RedisConnectionFactorySupport.createClusterConnectionFactory(
        clientResources,
        redisProperties,
        appRedisProperties,
        ReadFrom.MASTER,
    )

    @Bean
    fun replicaRedisConnectionFactory(
        clientResources: ClientResources,
        redisProperties: RedisProperties,
        appRedisProperties: AppRedisProperties,
    ): RedisConnectionFactory = RedisConnectionFactorySupport.createClusterConnectionFactory(
        clientResources,
        redisProperties,
        appRedisProperties,
        ReadFrom.REPLICA_PREFERRED,
    )

    @Bean
    fun stringRedisTemplate(
        @Qualifier("masterRedisConnectionFactory") masterRedisConnectionFactory: RedisConnectionFactory,
    ): StringRedisTemplate = StringRedisTemplate(masterRedisConnectionFactory)

    @Bean("redisTemplate")
    @Primary
    fun redisTemplate(
        @Qualifier("masterRedisConnectionFactory") cf: RedisConnectionFactory,
    ): RedisTemplate<String, String> = RedisConnectionFactorySupport.createStringRedisTemplate(cf)

    @Bean("masterHashRedisTemplate")
    fun masterHashRedisTemplate(
        @Qualifier("masterRedisConnectionFactory") masterRedisConnectionFactory: RedisConnectionFactory,
    ): RedisTemplate<String, String> =
        RedisConnectionFactorySupport.createStringRedisTemplate(masterRedisConnectionFactory)

    @Bean("replicaHashRedisTemplate")
    fun replicaHashRedisTemplate(
        @Qualifier("replicaRedisConnectionFactory") replicaRedisConnectionFactory: RedisConnectionFactory,
    ): RedisTemplate<String, String> =
        RedisConnectionFactorySupport.createStringRedisTemplate(replicaRedisConnectionFactory)

    @Bean
    fun redisCollectionCache(): Cache<String, RedisCollection<String>> =
        Caffeine.newBuilder()
            .maximumSize(1_000) // TODO: 조절하기
            .expireAfterAccess(Duration.ofDays(3)) // TODO: 조절하기
            .build()

    @Bean("warmUpChatRoom_lua")
    fun warmUpChatRoom(): RedisScript<Boolean> = script("warmUpChatRoom")

    @Bean("warmUpChatRoomList_lua")
    fun warmUpChatRoomList(): RedisScript<Boolean> = script("warmUpChatRoomList")

    @Bean("rebuildPopularRoomIndex_lua")
    fun rebuildPopularRoomIndex(): RedisScript<Boolean> = script("rebuildPopularRoomIndex")

    @Bean("deleteChatRoom_lua")
    fun deleteChatRoom(): RedisScript<Boolean> = script("deleteChatRoom")

    @Bean("storeChatMessage_lua")
    fun storeChatMessage(): RedisScript<Boolean> = script("storeChatMessage")

    @Bean("warmUpChatMessageList_lua")
    fun warmUpChatMessageList(): RedisScript<Boolean> = script("storeChatMessageList")

    @Bean("deleteChatMessage_lua")
    fun deleteChatMessage(): RedisScript<Long> = script("deleteChatMessage")

    @Bean("removeExpiredChatMessages_lua")
    fun removeExpiredChatMessages(): RedisScript<Long> = script("removeExpiredChatMessages")

    @Bean("listLatestChatMessages_lua")
    fun listLatestChatMessages(): RedisScript<List<*>> = script("listLatestChatMessages")

    @Bean("listChatMessagesBefore_lua")
    fun listChatMessagesBefore(): RedisScript<List<*>> = script("listChatMessagesBefore")

    @Bean("invalidateChatRoomActivity_lua")
    fun invalidateChatRoomActivity(): RedisScript<Boolean> = script("invalidateChatRoomActivity")

    @Bean("addPopularChatRoom_lua")
    fun addPopularChatRoom(): RedisScript<Long> = script("addPopularChatRoom")

    @Bean("invalidateChatRoom_lua")
    fun invalidateChatRoom(): RedisScript<Boolean> = script("invalidateChatRoom")

    @Bean("updateChatRoomLastReadSeq_lua")
    fun updateChatRoomLastReadSeq(): RedisScript<Boolean> = script("updateChatRoomLastReadSeq")

    @Bean("rebuildMyActiveRoomIndex_lua")
    fun rebuildMyActiveRoomIndex(): RedisScript<Boolean> = script("rebuildMyActiveRoomIndex")

    @Bean("claimDirtyChatRooms_lua")
    fun claimDirtyChatRooms(): RedisScript<List<*>> = script("claimDirtyChatRooms")

    @Bean("projectChatRoomActivity_lua")
    fun projectChatRoomActivity(): RedisScript<List<*>> = script("projectChatRoomActivity")

    @Bean("reclaimStalledChatRooms_lua")
    fun reclaimStalledChatRooms(): RedisScript<List<*>> = script("reclaimStalledChatRooms")

    @Bean("rebuildChatRoomActivity_lua")
    fun rebuildChatRoomActivity(): RedisScript<Long> = script("rebuildChatRoomActivity")

    @Bean("requeueDirtyChatRoom_lua")
    fun requeueDirtyChatRoom(): RedisScript<Boolean> = script("requeueDirtyChatRoom")
}

// 결과 타입은 Long.class 처럼 객체 타입이어야 Redis 가 응답을 변환한다.
private inline fun <reified T : Any> script(name: String): RedisScript<T> =
    RedisScript.of(ClassPathResource("META-INF/scripts/$name.lua"), T::class.javaObjectType)
