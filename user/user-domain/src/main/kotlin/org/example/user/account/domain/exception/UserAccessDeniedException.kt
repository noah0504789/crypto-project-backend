package org.example.user.account.domain.exception

import org.example.common.exception.ForbiddenException
import java.util.UUID

class UserAccessDeniedException(publicId: UUID, actorPublicId: UUID?) :
    ForbiddenException("Not the owner of publicId=$publicId, actorPublicId=$actorPublicId")
