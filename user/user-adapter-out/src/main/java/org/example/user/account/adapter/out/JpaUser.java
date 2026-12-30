package org.example.user.account.adapter.out;

import jakarta.persistence.*;
import lombok.*;
import org.example.common.id.annotation.SnowflakeId;
import org.example.common.jpa.BaseEntity;
import org.example.user.account.domain.model.User;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Entity
@Table(name = "user")
@Getter
@Builder(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class JpaUser extends BaseEntity {

    @Id
    @SnowflakeId
    private Long id;

    @Column(name = "public_id", nullable = false, unique = true, updatable = false)
    private UUID publicId;
    private String sub;

    @Column(nullable = false)
    private String email;

    @Column(unique = true)
    private String nickname;
    private String password;

    @Builder.Default
    @ElementCollection
    @CollectionTable(name = "user_role", joinColumns = @JoinColumn(name = "user_id", nullable = false))
    private Set<JpaUserRole> roles = new HashSet<>();

    @PrePersist
    public void init() {
        if (publicId == null) {
            publicId = UUID.randomUUID();
        }

        if (roles == null) {
            roles = new HashSet<>();
        }
    }

    public static JpaUser fromDomain(User user) {
        return JpaUser.builder()
                .id(user.getId())
                .publicId(user.getPublicId())
                .sub(user.getSub())
                .email(user.getEmail())
                .nickname(user.getNickname())
                .password(user.getPassword())
                .roles(user.getRoles().stream().map(JpaUserRole::fromDomain).collect(Collectors.toSet()))
                .build();
    }

    public User toDomain() {
        return User.rehydrate(
                id,
                publicId,
                sub,
                email,
                nickname,
                password,
                roles == null ? new HashSet<>() : roles.stream().map(JpaUserRole::toDomain).collect(Collectors.toSet()),
                createdAt,
                updatedAt
        );
    }

    public void updateProfile(User user) {
        this.nickname = user.getNickname();
    }
}
