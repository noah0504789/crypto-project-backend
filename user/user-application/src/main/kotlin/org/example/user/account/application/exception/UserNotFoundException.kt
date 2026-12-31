package org.example.user.account.application.exception

import org.example.common.exception.ResourceNotFoundException
import java.util.UUID

class UserNotFoundException(publicId: UUID) : ResourceNotFoundException("User not found. publicId=$publicId")
