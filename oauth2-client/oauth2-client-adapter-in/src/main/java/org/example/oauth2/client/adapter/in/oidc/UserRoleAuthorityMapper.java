package org.example.oauth2.client.adapter.in.oidc;

import org.example.common.enums.RoleKey;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

public final class UserRoleAuthorityMapper {

    private UserRoleAuthorityMapper() {
    }

    public static Collection<? extends GrantedAuthority> toAuthorities(List<String> roles) {
        if (roles == null || roles.isEmpty()) {
            return List.of(new SimpleGrantedAuthority(RoleKey.DEFAULT_USER.value()));
        }

        List<SimpleGrantedAuthority> authorities = roles.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(role -> !role.isBlank())
                .map(UserRoleAuthorityMapper::normalizeRole)
                .distinct()
                .map(SimpleGrantedAuthority::new)
                .toList();

        if (authorities.isEmpty()) {
            return List.of(new SimpleGrantedAuthority(RoleKey.DEFAULT_USER.value()));
        }

        return authorities;
    }

    private static String normalizeRole(String role) {
        return role.startsWith(RoleKey.PREFIX.value()) ? role : RoleKey.PREFIX.value() + role;
    }
}
