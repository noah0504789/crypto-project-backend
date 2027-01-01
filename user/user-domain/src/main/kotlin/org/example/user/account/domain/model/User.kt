package org.example.user.account.domain.model

import org.example.common.time.ServiceTimeConverter
import org.example.user.account.domain.exception.UserAccessDeniedException
import org.example.user.role.domain.model.RoleEnum
import org.example.user.role.domain.model.UserRole
import java.time.Instant
import java.time.LocalDateTime
import java.util.Collections
import java.util.UUID

class User private constructor(
    val id: Long? = null,
    val publicId: UUID,
    val sub: String? = null,
    val email: String,
    nickname: String?,
    val password: String? = null,
    roles: Set<UserRole> = emptySet(),
    val createdAt: LocalDateTime? = null,
    val updatedAt: LocalDateTime? = null,
) {

    var nickname: String? = nickname
        private set

    private val grantedRoles: MutableSet<UserRole> = HashSet(roles)

    val roles: Set<UserRole>
        get() = Collections.unmodifiableSet(grantedRoles)

    val roleNames: List<String>
        get() = grantedRoles.map { it.role.getName() }

    fun hasRole(role: RoleEnum?): Boolean = grantedRoles.any { it.role == role }

    /** 이미 가진 역할이면 처음 부여한 시각을 유지한다. */
    fun addRole(role: RoleEnum?, grantedAt: Instant) {
        requireNotNull(role) { "role must not be null" }

        if (!hasRole(role)) {
            grantedRoles.add(UserRole(role, grantedAt))
        }
    }

    fun validateOwner(actorPublicId: UUID?) {
        if (publicId != actorPublicId) {
            throw UserAccessDeniedException(publicId, actorPublicId)
        }
    }

    fun updateNickname(nickname: String) {
        this.nickname = nickname
    }

    fun createdAtInstant(): Instant? = ServiceTimeConverter.toInstant(createdAt)

    companion object {

        @JvmStatic
        val defaultRole: RoleEnum
            get() = RoleEnum.USER

        @JvmStatic
        fun ofLocal(email: String, nickname: String, encodedPassword: String): User =
            User(publicId = UUID.randomUUID(), email = email, nickname = nickname, password = encodedPassword)

        @JvmStatic
        fun ofOAuth2(sub: String, email: String, nickname: String): User =
            User(publicId = UUID.randomUUID(), sub = sub, email = email, nickname = nickname)

        @JvmStatic
        fun rehydrate(
            id: Long?,
            publicId: UUID,
            sub: String?,
            email: String,
            nickname: String?,
            password: String?,
            roles: Set<UserRole>,
            createdAt: LocalDateTime?,
            updatedAt: LocalDateTime?,
        ): User = User(id, publicId, sub, email, nickname, password, roles, createdAt, updatedAt)
    }
}
