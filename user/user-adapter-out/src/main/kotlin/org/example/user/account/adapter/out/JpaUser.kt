package org.example.user.account.adapter.out

import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.Table
import org.example.common.id.annotation.SnowflakeId
import org.example.common.jpa.BaseEntity
import org.example.user.account.domain.model.User
import java.util.UUID

@Entity
@Table(name = "user")
class JpaUser private constructor(
    @Id
    @SnowflakeId
    val id: Long?,

    @Column(name = "public_id", nullable = false, unique = true, updatable = false)
    val publicId: UUID,

    val sub: String?,

    @Column(nullable = false)
    val email: String,

    nickname: String?,

    val password: String?,

    @ElementCollection
    @CollectionTable(name = "user_role", joinColumns = [JoinColumn(name = "user_id", nullable = false)])
    val roles: MutableSet<JpaUserRole>,
) : BaseEntity() {

    @Column(unique = true)
    var nickname: String? = nickname
        protected set

    fun toDomain(): User = User.rehydrate(
        id,
        publicId,
        sub,
        email,
        nickname,
        password,
        roles.map { it.toDomain() }.toSet(),
        createdAt,
        updatedAt,
    )

    fun updateProfile(user: User) {
        nickname = user.nickname
    }

    companion object {

        @JvmStatic
        fun fromDomain(user: User): JpaUser = JpaUser(
            id = user.id,
            publicId = user.publicId,
            sub = user.sub,
            email = user.email,
            nickname = user.nickname,
            password = user.password,
            roles = user.roles.map { JpaUserRole.fromDomain(it) }.toMutableSet(),
        )
    }
}
