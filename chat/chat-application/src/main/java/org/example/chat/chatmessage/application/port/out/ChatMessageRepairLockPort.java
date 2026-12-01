package org.example.chat.chatmessage.application.port.out;

import java.util.function.Supplier;

public interface ChatMessageRepairLockPort {

    <T> T executeWithLock(String key, Supplier<T> supplier);
}
