package org.example.oauth2.authorizationserver.token.adapter.out.vault

import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.ObjectMapper
import org.example.common.enums.JwtHeaderKey
import org.example.common.properties.JwtProperties
import org.example.oauth2.authorizationserver.token.adapter.out.vault.dto.SignRequest
import org.example.oauth2.authorizationserver.token.adapter.out.vault.dto.SignResponse
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtEncoder
import org.springframework.security.oauth2.jwt.JwtEncoderParameters
import org.springframework.security.oauth2.jwt.JwtEncodingException
import org.springframework.stereotype.Component
import org.springframework.web.client.RestTemplate
import java.time.Instant
import java.util.Base64

@Component
class Rs256JwtEncoder(
    private val jwtProperties: JwtProperties,
    private val objectMapper: ObjectMapper,
    private val jwtRestTemplate: RestTemplate,
) : JwtEncoder {

    private val b64uEncoder = Base64.getUrlEncoder().withoutPadding()

    override fun encode(parameters: JwtEncoderParameters): Jwt =
        try {
            val headers = buildHeaders(parameters)
            val claims = LinkedHashMap<String, Any>(parameters.claims.claims)

            val issuedAt = claims["iat"]?.let { toInstant(it) }
            val expiresAt = claims["exp"]?.let { toInstant(it) }

            normalizeNumericDateClaims(claims)

            val headerB64u = encodeJson(headers)
            val payloadB64u = encodeJson(claims)
            val sigB64u = requestSignature(headerB64u, payloadB64u)

            Jwt.withTokenValue("$headerB64u.$payloadB64u.$sigB64u")
                .headers { it.putAll(headers) }
                .claims { it.putAll(claims) }
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .build()
        } catch (e: JwtEncodingException) {
            throw e
        } catch (e: Exception) {
            throw JwtEncodingException("Failed to encode JWT", e)
        }

    private fun buildHeaders(parameters: JwtEncoderParameters): Map<String, Any> =
        LinkedHashMap<String, Any>(parameters.jwsHeader!!.headers).apply {
            put("alg", JwtHeaderKey.DEFAULT_ALGORITHM.value())
            put("typ", JwtHeaderKey.DEFAULT_TYPE.value())
            put("kid", getKeyId())
        }

    private fun getKeyId(): String {
        val keyName: String? = jwtProperties.keyName()
        val keyVersion: Int? = jwtProperties.keyVersion()

        if (keyName.isNullOrBlank()) {
            throw JwtEncodingException("JWT keyName is empty")
        }
        if (keyVersion == null) {
            throw JwtEncodingException("JWT keyVersion is null")
        }

        return "$keyName:$keyVersion"
    }

    private fun normalizeNumericDateClaims(claims: MutableMap<String, Any>) {
        for (name in listOf("iat", "exp", "nbf")) {
            val value = claims[name] ?: continue
            claims[name] = toInstant(value).epochSecond
        }
    }

    private fun toInstant(value: Any): Instant =
        when (value) {
            is Instant -> value
            is Number -> Instant.ofEpochSecond(value.toLong())
            is String ->
                if (value.matches(EPOCH_SECOND)) Instant.ofEpochSecond(value.toLong()) else Instant.parse(value)
            else -> throw JwtEncodingException("Unsupported instant claim type: ${value.javaClass.name}")
        }

    private fun encodeJson(values: Map<String, Any>): String =
        try {
            b64uEncoder.encodeToString(objectMapper.writeValueAsBytes(values))
        } catch (e: JsonProcessingException) {
            throw JwtEncodingException("Failed to serialize JWT JSON", e)
        }

    private fun requestSignature(headerB64u: String, payloadB64u: String): String {
        val signRequest = SignRequest(jwtProperties.keyName(), jwtProperties.keyVersion(), headerB64u, payloadB64u)

        val signResponse =
            jwtRestTemplate.postForObject(jwtProperties.signUri(), signRequest, SignResponse::class.java)
                ?: throw JwtEncodingException("JWT sign response is null")

        return signResponse.sigB64u?.takeIf { it.isNotBlank() }
            ?: throw JwtEncodingException("JWT signature is empty")
    }

    private companion object {
        val EPOCH_SECOND = Regex("\\d+")
    }
}
