package org.example.configserver.vault.adapter.out

import org.example.configserver.vault.adapter.out.dto.VaultSignRequest
import org.example.configserver.vault.adapter.out.properties.VaultTransitProperties
import org.example.configserver.vault.dto.VaultTransitSignResult
import org.example.configserver.vault.port.out.VaultTransitSignPort
import org.springframework.stereotype.Component
import org.springframework.vault.core.VaultTemplate

@Component
class VaultTransitSigner(
    private val vaultTemplate: VaultTemplate,
    private val vaultTransitProperties: VaultTransitProperties,
) : VaultTransitSignPort {

    override fun sign(keyName: String, keyVersion: Int?, digestB64: String): VaultTransitSignResult {
        val transitRequest = VaultSignRequest(
            input = digestB64,
            prehashed = true,
            hash_algorithm = "sha2-256",
            signature_algorithm = "pkcs1v15",
            key_version = keyVersion,
        )

        val data = vaultTemplate.write(vaultTransitProperties.signPathPrefix + keyName, transitRequest)?.data
            ?: throw IllegalStateException("Vault sign response is empty. keyName=$keyName")

        return VaultTransitSignResult(data["signature"].toString(), data["key_version"].toString())
    }
}
