package org.example.configserver.vault.dto

import org.example.configserver.vault.kidOf

data class VaultTransitPublicKeyInfo(
    val keyName: String,
    val version: String,
    val publicKeyPem: String,
) {

    fun kid(): String = kidOf(keyName, version)
}
