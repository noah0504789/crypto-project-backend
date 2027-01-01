package org.example.oauth2.client.adapter.`in`.oidc

import org.example.common.enums.RoleKey
import org.springframework.security.core.GrantedAuthority
import org.springframework.security.core.authority.SimpleGrantedAuthority

object UserRoleAuthorityMapper {

    fun toAuthorities(roles: List<String>): Collection<GrantedAuthority> = roles
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .map { normalizeRole(it) }
        .distinct()
        .ifEmpty { listOf(RoleKey.DEFAULT_USER.value()) }
        .map { SimpleGrantedAuthority(it) }

    private fun normalizeRole(role: String): String {
        val prefix = RoleKey.PREFIX.value()

        return if (role.startsWith(prefix)) role else prefix + role
    }
}
