package org.example.chat.infra.config;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.lettuce.core.ReadFrom;
import io.lettuce.core.resource.ClientResources;
import org.example.common.properties.AppRedisProperties;
import org.example.common.redis.support.RedisConnectionFactorySupport;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.data.redis.support.collections.RedisCollection;

import java.time.Duration;
import java.util.List;

@Configuration
public class RedisConfig {

    @Bean
    public RedisConnectionFactory masterRedisConnectionFactory(ClientResources clientResources, RedisProperties redisProperties, AppRedisProperties appRedisProperties) {
        return RedisConnectionFactorySupport.createClusterConnectionFactory(clientResources, redisProperties, appRedisProperties, ReadFrom.MASTER);
    }

    @Bean
    public RedisConnectionFactory replicaRedisConnectionFactory(ClientResources clientResources, RedisProperties redisProperties, AppRedisProperties appRedisProperties) {
        return RedisConnectionFactorySupport.createClusterConnectionFactory(clientResources, redisProperties, appRedisProperties, ReadFrom.REPLICA_PREFERRED);
    }

    @Bean
    public StringRedisTemplate stringRedisTemplate(
            @Qualifier("masterRedisConnectionFactory") RedisConnectionFactory masterRedisConnectionFactory) {
        return new StringRedisTemplate(masterRedisConnectionFactory);
    }

    @Bean("redisTemplate")
    @Primary
    public RedisTemplate<String, String> redisTemplate(
            @Qualifier("masterRedisConnectionFactory") RedisConnectionFactory cf
    ) {
        return RedisConnectionFactorySupport.createStringRedisTemplate(cf);
    }

    @Bean("masterHashRedisTemplate")
    public RedisTemplate<String, String> masterHashRedisTemplate(
            @Qualifier("masterRedisConnectionFactory") RedisConnectionFactory masterRedisConnectionFactory
    ) {
        return RedisConnectionFactorySupport.createStringRedisTemplate(masterRedisConnectionFactory);
    }

    @Bean("replicaHashRedisTemplate")
    public RedisTemplate<String, String> replicaHashRedisTemplate(
            @Qualifier("replicaRedisConnectionFactory") RedisConnectionFactory replicaRedisConnectionFactory
    ) {
        return RedisConnectionFactorySupport.createStringRedisTemplate(replicaRedisConnectionFactory);
    }

    @Bean
    public Cache<String, RedisCollection<String>> redisCollectionCache() {
       return Caffeine.newBuilder()
               .maximumSize(1_000) // TODO: 조절하기
               .expireAfterAccess(Duration.ofDays(3)) // TODO: 조절하기
               .build();
    }

    @Bean("warmUpChatRoom_lua")
    public RedisScript<Boolean> warmUpChatRoom() {
        return RedisScript.of(new ClassPathResource("META-INF/scripts/warmUpChatRoom.lua"), Boolean.class);
    }

    @Bean("warmUpChatRoomList_lua")
    public RedisScript<Boolean> warmUpChatRoomList() {
        return RedisScript.of(new ClassPathResource("META-INF/scripts/warmUpChatRoomList.lua"), Boolean.class);
    }

    @Bean("rebuildPopularRoomIndex_lua")
    public RedisScript<Boolean> rebuildPopularRoomIndex() {
        return RedisScript.of(new ClassPathResource("META-INF/scripts/rebuildPopularRoomIndex.lua"), Boolean.class);
    }


    @Bean("deleteChatRoom_lua")
    public RedisScript<Boolean> deleteChatRoom() {
        return RedisScript.of(new ClassPathResource("META-INF/scripts/deleteChatRoom.lua"), Boolean.class);
    }

    @Bean("storeChatMessage_lua")
    public RedisScript<Boolean> storeChatMessage() {
        return RedisScript.of(new ClassPathResource("META-INF/scripts/storeChatMessage.lua"), Boolean.class);
    }

    @Bean("warmUpChatMessageList_lua")
    public RedisScript<Boolean> warmUpChatMessageList() {
        return RedisScript.of(new ClassPathResource("META-INF/scripts/storeChatMessageList.lua"), Boolean.class);
    }

    @Bean("deleteChatMessage_lua")
    public RedisScript<Long> deleteChatMessage() {
        return RedisScript.of(new ClassPathResource("META-INF/scripts/deleteChatMessage.lua"), Long.class);
    }

    @Bean("touchChatMessageAccess_lua")
    public RedisScript<Long> touchChatMessageAccess() {
        return RedisScript.of(new ClassPathResource("META-INF/scripts/touchChatMessageAccess.lua"), Long.class);
    }

    @Bean("listLatestChatMessages_lua")
    public RedisScript<List> listLatestChatMessages() {
        return RedisScript.of(new ClassPathResource("META-INF/scripts/listLatestChatMessages.lua"), List.class);
    }

    @Bean("listChatMessagesBefore_lua")
    public RedisScript<List> listChatMessagesBefore() {
        return RedisScript.of(new ClassPathResource("META-INF/scripts/listChatMessagesBefore.lua"), List.class);
    }

    @Bean("migrateChatMessageCache_lua")
    public RedisScript<Long> migrateChatMessageCache() {
        return RedisScript.of(new ClassPathResource("META-INF/scripts/migrateChatMessageCache.lua"), Long.class);
    }

    @Bean("invalidateChatRoomActivity_lua")
    public RedisScript<Boolean> invalidateChatRoomActivity() {
        return RedisScript.of(new ClassPathResource("META-INF/scripts/invalidateChatRoomActivity.lua"), Boolean.class);
    }

    @Bean("addPopularChatRoom_lua")
    public RedisScript<Long> addPopularChatRoom() {
        return RedisScript.of(new ClassPathResource("META-INF/scripts/addPopularChatRoom.lua"), Long.class);
    }

    @Bean("invalidateChatRoom_lua")
    public RedisScript<Boolean> invalidateChatRoom() {
        return RedisScript.of(new ClassPathResource("META-INF/scripts/invalidateChatRoom.lua"), Boolean.class);
    }

    @Bean("updateChatRoomLastReadSeq_lua")
    public RedisScript<Boolean> updateChatRoomLastReadSeq() {
        return RedisScript.of(new ClassPathResource("META-INF/scripts/updateChatRoomLastReadSeq.lua"), Boolean.class);
    }

    @Bean("rebuildMyActiveRoomIndex_lua")
    public RedisScript<Boolean> rebuildMyActiveRoomIndex() {
        return RedisScript.of(new ClassPathResource("META-INF/scripts/rebuildMyActiveRoomIndex.lua"), Boolean.class);
    }

    @Bean("claimDirtyChatRooms_lua")
    public RedisScript<List> claimDirtyChatRooms() {
        return RedisScript.of(new ClassPathResource("META-INF/scripts/claimDirtyChatRooms.lua"), List.class);
    }

    @Bean("projectChatRoomActivity_lua")
    public RedisScript<List> projectChatRoomActivity() {
        return RedisScript.of(new ClassPathResource("META-INF/scripts/projectChatRoomActivity.lua"), List.class);
    }

    @Bean("reclaimStalledChatRooms_lua")
    public RedisScript<List> reclaimStalledChatRooms() {
        return RedisScript.of(new ClassPathResource("META-INF/scripts/reclaimStalledChatRooms.lua"), List.class);
    }

    @Bean("rebuildChatRoomActivity_lua")
    public RedisScript<Long> rebuildChatRoomActivity() {
        return RedisScript.of(new ClassPathResource("META-INF/scripts/rebuildChatRoomActivity.lua"), Long.class);
    }

    @Bean("requeueDirtyChatRoom_lua")
    public RedisScript<Boolean> requeueDirtyChatRoom() {
        return RedisScript.of(new ClassPathResource("META-INF/scripts/requeueDirtyChatRoom.lua"), Boolean.class);
    }

}
