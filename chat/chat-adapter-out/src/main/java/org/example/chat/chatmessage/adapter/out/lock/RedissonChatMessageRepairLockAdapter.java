package org.example.chat.chatmessage.adapter.out.lock;

import lombok.RequiredArgsConstructor;
import org.example.chat.chatmessage.application.port.out.ChatMessageRepairLockPort;
import org.example.common.redisson.lock.DistributedLockExecutor;
import org.example.common.redisson.lock.DistributedLockPolicy;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

@Component
@RequiredArgsConstructor
public class RedissonChatMessageRepairLockAdapter implements ChatMessageRepairLockPort {

    private final DistributedLockExecutor distributedLockExecutor;

    @Override
    public <T> T executeWithLock(String key, Supplier<T> supplier) {
        return distributedLockExecutor.execute(key, supplier, DistributedLockPolicy.CACHE_WARM_UP);
    }
}
