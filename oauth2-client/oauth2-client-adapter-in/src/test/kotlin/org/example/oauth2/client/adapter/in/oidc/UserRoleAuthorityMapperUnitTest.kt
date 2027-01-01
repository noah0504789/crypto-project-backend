package org.example.oauth2.client.adapter.`in`.oidc

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class UserRoleAuthorityMapperUnitTest {

    @Test
    @DisplayName("공백과 중복을 없애고 ROLE_ 을 한 번만 붙인다")
    fun normalizesRoles() {
        assertThat(authorities(" USER ", "ROLE_USER", "", "  ", "ADMIN")).containsExactly("ROLE_USER", "ROLE_ADMIN")
    }

    @Test
    @DisplayName("쓸 수 있는 권한이 하나도 없으면 ROLE_USER 를 준다")
    fun fallsBackToDefaultRole() {
        assertThat(authorities()).containsExactly("ROLE_USER")
        assertThat(authorities("", " ")).containsExactly("ROLE_USER")
    }

    private fun authorities(vararg roles: String): List<String> =
        UserRoleAuthorityMapper.toAuthorities(roles.toList()).map { it.authority }
}
