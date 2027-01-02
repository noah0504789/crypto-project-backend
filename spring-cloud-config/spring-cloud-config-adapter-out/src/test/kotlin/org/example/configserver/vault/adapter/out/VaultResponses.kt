package org.example.configserver.vault.adapter.out

import org.springframework.vault.support.VaultResponse

internal fun vaultResponse(vararg fields: Pair<String, Any>): VaultResponse =
    VaultResponse().apply { data = mapOf(*fields) }
