package org.example.chat.cache.application.port.out;

import java.util.function.Supplier;

public interface CacheRepairPort {

    /** recheckAndLoad 는 캐시를 다시 보고, 없을 때만 저장소 조회와 warm-up 을 한다. */
    <T> T repair(String key, Supplier<T> recheckAndLoad);
}
