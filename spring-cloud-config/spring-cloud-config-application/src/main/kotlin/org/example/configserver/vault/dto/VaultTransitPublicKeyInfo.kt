package org.example.configserver.vault.dto

import org.example.configserver.vault.kidOf

data class VaultTransitPublicKeyInfo(
    val keyName: String,
    val version: String,
    val publicKeyPem: String,
) {

    val kid: String get() = kidOf(keyName, version)
}
