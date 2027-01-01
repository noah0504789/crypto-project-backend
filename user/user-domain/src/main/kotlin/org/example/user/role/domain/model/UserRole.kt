package org.example.user.role.domain.model

import java.time.Instant

@JvmRecord
data class UserRole(val role: RoleEnum, val grantedAt: Instant)
