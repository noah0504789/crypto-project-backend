package org.example.user.account.adapter.out;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.example.user.role.domain.model.RoleEnum;
import org.example.user.role.domain.model.UserRole;

import java.time.Instant;

/** Hibernate 가 값 비교로 바뀐 행만 고르므로 equals/hashCode 가 없으면 저장할 때마다 역할 행을 지우고 다시 넣는다. */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class JpaUserRole {

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private RoleEnum role;

    @Column(name = "granted_at", nullable = false)
    private Instant grantedAt;

    public static JpaUserRole fromDomain(UserRole userRole) {
        return new JpaUserRole(userRole.role(), userRole.grantedAt());
    }

    public UserRole toDomain() {
        return new UserRole(role, grantedAt);
    }
}
