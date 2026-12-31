package org.example.user.account.adapter.out

import org.example.user.account.application.port.out.UserPersistencePort
import org.example.user.account.application.service.result.UserProfileResult
import org.example.user.account.domain.model.User
import org.springframework.stereotype.Repository
import java.util.Optional
import java.util.UUID

@Repository
class JpaUserAdapter(private val userRepository: JpaUserRepository) : UserPersistencePort {

    override fun findByPublicId(publicId: UUID): Optional<User> =
        userRepository.findByPublicId(publicId).map { it.toDomain() }

    override fun findProfileByPublicId(publicId: UUID): Optional<UserProfileResult> =
        userRepository.findProfileByPublicId(publicId)

    override fun findByEmailWithRoles(email: String): Optional<User> =
        userRepository.findByEmailWithRoles(email).map { it.toDomain() }

    override fun existsByNickname(nickname: String): Boolean = userRepository.existsByNickname(nickname)

    override fun save(user: User): User = userRepository.saveAndFlush(JpaUser.fromDomain(user)).toDomain()

    override fun updateProfile(user: User) {
        val id = checkNotNull(user.id) { "User not found: null" }
        val jpaUser = userRepository.findById(id).orElseThrow { IllegalStateException("User not found: $id") }

        jpaUser.updateProfile(user)
    }
}
