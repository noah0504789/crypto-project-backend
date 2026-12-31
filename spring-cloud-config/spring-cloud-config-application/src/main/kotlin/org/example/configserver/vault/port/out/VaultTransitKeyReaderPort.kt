package org.example.configserver.vault.port.out

import org.example.configserver.vault.dto.VaultTransitPublicKeyInfo

interface VaultTransitKeyReaderPort {

    fun readLatestKey(keyName: String): VaultTransitPublicKeyInfo
}
