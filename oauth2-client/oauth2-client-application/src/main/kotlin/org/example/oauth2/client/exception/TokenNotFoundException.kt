package org.example.oauth2.client.exception

import org.example.common.exception.ResourceNotFoundException

class TokenNotFoundException(message: String) : ResourceNotFoundException(message)
