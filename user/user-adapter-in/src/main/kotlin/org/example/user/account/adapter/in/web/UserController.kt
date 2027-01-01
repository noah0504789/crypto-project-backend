package org.example.user.account.adapter.`in`.web

import jakarta.validation.Valid
import org.example.common.enums.HttpHeaderKey
import org.example.user.account.adapter.`in`.web.dto.UserCreateRequest
import org.example.user.account.adapter.`in`.web.dto.UserProfileUpdateRequest
import org.example.user.account.adapter.`in`.web.dto.UserResponse
import org.example.user.account.application.exception.UserNotFoundException
import org.example.user.account.application.port.`in`.UserCommandUseCase
import org.example.user.account.application.port.`in`.UserQueryUseCase
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.net.URI
import java.util.UUID

@RestController
@RequestMapping("\${api-path.user.base}")
class UserController(
    private val userQueryUseCase: UserQueryUseCase,
    private val userCommandUseCase: UserCommandUseCase,
) {

    @PostMapping("\${api-path.user.sign-up}")
    fun signUp(@RequestBody @Valid request: UserCreateRequest): ResponseEntity<Void> {
        userCommandUseCase.signUpLocal(request.toCommand())

        return ResponseEntity.created(URI.create("/")).build()
    }

    @GetMapping("\${api-path.user.me}")
    fun myProfile(@RequestHeader(HttpHeaderKey.USER_ID_VALUE) publicId: UUID): ResponseEntity<UserResponse> =
        ResponseEntity.ok(findProfile(publicId))

    @GetMapping("\${api-path.user.profile}")
    fun otherProfile(@PathVariable("publicId") publicId: UUID): ResponseEntity<UserResponse> =
        ResponseEntity.ok(findProfile(publicId))

    @PatchMapping("\${api-path.user.me}")
    fun updateProfile(
        @RequestHeader(HttpHeaderKey.USER_ID_VALUE) publicId: UUID,
        @RequestBody @Valid request: UserProfileUpdateRequest,
    ): ResponseEntity<Void> {
        if (request.isEmpty()) return ResponseEntity.badRequest().build()

        userCommandUseCase.updateProfile(request.toCommand(publicId))

        return ResponseEntity.noContent().build()
    }

    private fun findProfile(publicId: UUID): UserResponse =
        UserResponse.from(userQueryUseCase.findProfileByPublicId(publicId).orElseThrow { UserNotFoundException(publicId) })
}
