package org.example.websocket.gateway.websocket.adapter.out.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ThreadFactory

@Configuration
class OutboundSchedulerConfig {

    @Bean(name = ["chatMessageBatchScheduler"], destroyMethod = "shutdown")
    fun chatMessageBatchScheduler(): ScheduledExecutorService =
        Executors.newSingleThreadScheduledExecutor(daemonThreadFactory("chat-batch-"))

    @Bean(name = ["badgeCoalesceScheduler"], destroyMethod = "shutdown")
    fun badgeCoalesceScheduler(): ScheduledExecutorService =
        Executors.newSingleThreadScheduledExecutor(daemonThreadFactory("badge-coalesce-"))

    private fun daemonThreadFactory(name: String) = ThreadFactory { runnable ->
        Thread(runnable, name).apply { isDaemon = true }
    }
}
