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
            ?: error("Vault sign response is empty. keyName=$keyName")

        return VaultTransitSignResult(
            signature = data["signature"]?.toString() ?: error("Vault sign response is missing field=signature"),
            keyVersion = data["key_version"]?.toString() ?: error("Vault sign response is missing field=key_version"),
        )
    }
}
