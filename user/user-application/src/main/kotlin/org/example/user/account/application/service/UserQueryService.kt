package org.example.user.account.application.service

import org.example.user.account.application.port.`in`.UserQueryUseCase
import org.example.user.account.application.port.out.UserPersistencePort
import org.example.user.account.application.service.result.UserProfileResult
import org.example.user.account.domain.model.User
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.Optional
import java.util.UUID

@Service
class UserQueryService(private val userPersistencePort: UserPersistencePort) : UserQueryUseCase {

    @Transactional(readOnly = true)
    override fun findProfileByPublicId(publicId: UUID): Optional<UserProfileResult> =
        userPersistencePort.findProfileByPublicId(publicId)

    @Transactional(readOnly = true)
    override fun findByEmailWithRoles(email: String): Optional<User> = userPersistencePort.findByEmailWithRoles(email)
}
