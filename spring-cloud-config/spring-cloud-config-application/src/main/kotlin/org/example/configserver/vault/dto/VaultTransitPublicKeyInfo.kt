package org.example.configserver.vault.dto

@JvmRecord
data class VaultTransitPublicKeyInfo(
    val keyName: String,
    val version: String,
    val publicKeyPem: String,
) {

    fun kid(): String = "$keyName:$version"
}
