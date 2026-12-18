package org.example.user.account.application.port.out;

import org.example.user.account.application.service.result.UserProfileResult;
import org.example.user.account.domain.model.User;

import java.util.Optional;
import java.util.UUID;

public interface UserPersistencePort {

    User save(User user);

    void updateProfile(User user);

    /** 수정용 도메인 복원. 권한까지 읽는다. */
    Optional<User> findByPublicId(UUID publicId);

    /** 프로필 화면용. 권한을 읽지 않고 필요한 필드만 한 번에 읽는다. */
    Optional<UserProfileResult> findProfileByPublicId(UUID publicId);

    Optional<User> findByEmailWithRoles(String email);

    boolean existsByNickname(String nickname);
}
