package org.example.user.account.application.port.out

import org.example.user.account.application.service.result.UserProfileResult
import org.example.user.account.domain.model.User
import java.util.Optional
import java.util.UUID

interface UserPersistencePort {

    fun save(user: User): User

    fun updateProfile(user: User)

    /** 수정용 도메인 복원. 권한까지 읽는다. */
    fun findByPublicId(publicId: UUID): Optional<User>

    /** 프로필 화면용. 권한을 읽지 않고 필요한 필드만 한 번에 읽는다. */
    fun findProfileByPublicId(publicId: UUID): Optional<UserProfileResult>

    fun findByEmailWithRoles(email: String): Optional<User>

    fun existsByNickname(nickname: String): Boolean
}
