package org.example.user.account.adapter.out

import jakarta.persistence.Column
import jakarta.persistence.Embeddable
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import org.example.user.role.domain.model.RoleEnum
import org.example.user.role.domain.model.UserRole
import java.time.Instant

/** Hibernate 가 값 비교로 바뀐 행만 고르므로 data class 여야 한다. 아니면 저장할 때마다 역할 행을 지우고 다시 넣는다. */
@Embeddable
data class JpaUserRole(
    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    val role: RoleEnum,

    @Column(name = "granted_at", nullable = false)
    val grantedAt: Instant,
) {

    fun toDomain(): UserRole = UserRole(role, grantedAt)

    companion object {

        fun fromDomain(userRole: UserRole): JpaUserRole = JpaUserRole(userRole.role, userRole.grantedAt)
    }
}
