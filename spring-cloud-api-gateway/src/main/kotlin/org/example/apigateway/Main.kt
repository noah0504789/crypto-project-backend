package org.example.apigateway

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication

@SpringBootApplication(scanBasePackages = ["org.example"])
@ConfigurationPropertiesScan(basePackages = ["org.example"])
class Main

fun main(args: Array<String>) {
    runApplication<Main>(*args)
}
