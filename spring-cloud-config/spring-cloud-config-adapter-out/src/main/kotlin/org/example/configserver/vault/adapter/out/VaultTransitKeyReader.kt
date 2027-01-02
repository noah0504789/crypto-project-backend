package org.example.configserver.vault.adapter.out

import org.example.configserver.vault.adapter.out.properties.VaultTransitProperties
import org.example.configserver.vault.dto.VaultTransitPublicKeyInfo
import org.example.configserver.vault.exception.ConfigInfrastructureException
import org.example.configserver.vault.exception.VaultKeyNotFoundException
import org.example.configserver.vault.port.out.VaultTransitKeyReaderPort
import org.springframework.stereotype.Component
import org.springframework.vault.core.VaultTemplate

@Component
class VaultTransitKeyReader(
    private val vaultTemplate: VaultTemplate,
    private val vaultTransitProperties: VaultTransitProperties,
) : VaultTransitKeyReaderPort {

    override fun readLatestKey(keyName: String): VaultTransitPublicKeyInfo {
        // VaultTemplate.read 는 non-null 로 표시돼 있지만 키가 없으면 null 을 준다.
        @Suppress("UNNECESSARY_SAFE_CALL")
        val data = vaultTemplate.read(vaultTransitProperties.keyPathPrefix + keyName)?.data
            ?: throw VaultKeyNotFoundException("Vault key response is empty. keyName=$keyName")

        val latestVersion = data["latest_version"]?.toString()
            ?: throw ConfigInfrastructureException("Vault field is missing. field=latest_version")
        val meta = data.mapAt("keys")
            .mapAt(latestVersion, path = "keys.$latestVersion")
        val publicKeyPem = meta["public_key"]?.toString()
            ?: throw ConfigInfrastructureException("Vault field is missing. field=keys.$latestVersion.public_key")

        return VaultTransitPublicKeyInfo(keyName, latestVersion, publicKeyPem)
    }

    private fun Map<*, *>.mapAt(key: String, path: String = key): Map<*, *> =
        this[key] as? Map<*, *> ?: throw ConfigInfrastructureException("Vault field is not map. field=$path")
}
