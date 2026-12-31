package org.example.configserver.jwks.adapter.`in`

import org.example.configserver.jwks.JwksService
import org.example.configserver.sign.JwtSigningService
import org.example.configserver.sign.dto.SignRequest
import org.example.configserver.sign.dto.SignResponse
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
class JwksController(
    private val jwksService: JwksService,
    private val jwtSigningService: JwtSigningService,
) {

    @GetMapping("\${api-path.jwks}")
    fun jwks(@RequestParam("keyName") keyName: String): Map<String, Any> = jwksService.getJwks(keyName)

    @PostMapping("\${api-path.sign}")
    fun sign(@RequestBody request: SignRequest): SignResponse = jwtSigningService.sign(request)
}
