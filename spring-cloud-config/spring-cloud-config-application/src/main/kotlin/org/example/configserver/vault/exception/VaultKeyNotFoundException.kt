package org.example.configserver.vault.exception

import org.example.common.exception.ResourceNotFoundException

class VaultKeyNotFoundException(message: String) : ResourceNotFoundException(message)
