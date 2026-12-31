package org.example.user.account.adapter.out

import org.example.user.account.application.service.result.UserProfileResult
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.Optional
import java.util.UUID

interface JpaUserRepository : JpaRepository<JpaUser, Long> {

    fun findByPublicId(publicId: UUID): Optional<JpaUser>

    @Query(
        """
        select new org.example.user.account.application.service.result.UserProfileResult(
            u.publicId, u.nickname, u.email, u.createdAt
        )
        from JpaUser u
        where u.publicId = :publicId
        """,
    )
    fun findProfileByPublicId(@Param("publicId") publicId: UUID): Optional<UserProfileResult>

    @Query(
        """
        select distinct u
        from JpaUser u
        left join fetch u.roles
        where u.email = :email
        """,
    )
    fun findByEmailWithRoles(@Param("email") email: String): Optional<JpaUser>

    fun existsByNickname(nickname: String): Boolean
}
