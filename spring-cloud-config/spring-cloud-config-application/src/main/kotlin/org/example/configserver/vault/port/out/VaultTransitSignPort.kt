package org.example.configserver.vault.port.out

import org.example.configserver.vault.dto.VaultTransitSignResult

interface VaultTransitSignPort {

    fun sign(keyName: String, keyVersion: Int?, digestB64: String): VaultTransitSignResult
}
