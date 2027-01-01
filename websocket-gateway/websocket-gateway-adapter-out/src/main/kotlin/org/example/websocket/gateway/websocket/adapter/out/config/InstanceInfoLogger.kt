package org.example.websocket.gateway.websocket.adapter.out.config

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.stereotype.Component

@Component
class InstanceInfoLogger : ApplicationRunner {

    private val log = LoggerFactory.getLogger(javaClass)

    @Value("\${app.instance-id}")
    private var instanceId: String = ""

    override fun run(args: ApplicationArguments) {
        log.info("[ws] websocket-gateway instance-id={}", instanceId)
    }
}
