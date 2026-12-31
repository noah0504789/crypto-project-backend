package org.example.configserver.vault.adapter.out.dto

import com.fasterxml.jackson.databind.ObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class VaultSignRequestJsonFormatUnitTest {

    @Test
    @DisplayName("Vault Transit 서명 API가 요구하는 JSON 필드 이름을 유지한다")
    fun keepsVaultFieldNames() {
        val mapper = ObjectMapper()

        val json = mapper.writeValueAsString(VaultSignRequest("digest", true, "sha2-256", "pkcs1v15", 5))

        assertThat(mapper.readTree(json)).isEqualTo(
            mapper.readTree(
                """
                {"input":"digest","prehashed":true,"hash_algorithm":"sha2-256",
                 "signature_algorithm":"pkcs1v15","key_version":5}
                """,
            ),
        )
    }
}
