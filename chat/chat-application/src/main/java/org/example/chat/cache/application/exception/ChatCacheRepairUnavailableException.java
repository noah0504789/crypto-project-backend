package org.example.chat.cache.application.exception;

import org.example.common.exception.ServiceUnavailableException;

/** 캐시 repair 의 조회가 일시 장애(시간 제한 초과 포함)로 끝났다. 빈 결과나 부분 목록으로 대체하지 않는다. */
public class ChatCacheRepairUnavailableException extends ServiceUnavailableException {

    public ChatCacheRepairUnavailableException(String key, long retryAfterSeconds, Throwable cause) {
        super("cache repair temporarily unavailable. key=" + key, retryAfterSeconds, cause);
    }
}
