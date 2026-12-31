package org.example.user.account.adapter.`in`.web

import org.example.common.enums.HttpHeaderKey
import org.example.common.test.config.TestBootApplication
import org.example.common.validation.NotBlankIfPresentValidator
import org.example.common.web.exception.GlobalExceptionHandler
import org.example.user.account.application.port.`in`.UserCommandUseCase
import org.example.user.account.application.port.`in`.UserQueryUseCase
import org.example.user.account.application.port.out.UserPersistencePort
import org.example.user.account.application.service.command.SignUpLocalCommand
import org.example.user.account.application.service.result.UserProfileResult
import org.example.user.account.application.validation.UniqueUserNicknameValidator
import org.hamcrest.Matchers.containsInAnyOrder
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.BDDMockito.given
import org.mockito.BDDMockito.then
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest
import org.springframework.http.MediaType
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.json.JsonCompareMode
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDateTime
import java.util.Optional
import java.util.UUID

@WebMvcTest(UserController::class)
@ContextConfiguration(
    classes = [
        TestBootApplication::class,
        UserController::class,
        NotBlankIfPresentValidator::class,
        UniqueUserNicknameValidator::class,
        GlobalExceptionHandler::class,
    ],
)
class UserControllerContractE2ETest(@Autowired private val mockMvc: MockMvc) {

    @MockitoBean
    private lateinit var userQueryUseCase: UserQueryUseCase

    @MockitoBean
    private lateinit var userCommandUseCase: UserCommandUseCase

    @MockitoBean
    private lateinit var userPersistencePort: UserPersistencePort

    @Test
    @DisplayName("회원가입 JSON 의 필드 이름을 그대로 읽는다")
    fun readsSignUpJson() {
        signUp("""{"email":"a@test.com","nickname":"노아_1","password":"password1"}""").andExpect(status().isCreated)

        then(userCommandUseCase).should().signUpLocal(SignUpLocalCommand("a@test.com", "노아_1", "password1"))
    }

    @ParameterizedTest
    @ValueSource(strings = ["{}", """{"email":null,"nickname":null,"password":null}"""])
    @DisplayName("회원가입 필드가 빠지면 필드마다 NotBlank 오류를 돌려준다")
    fun rejectsMissingSignUpFields(body: String) {
        signUp(body)
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.errors[*].field").value(containsInAnyOrder("email", "nickname", "password")))
            .andExpect(jsonPath("$.errors[*].code").value(containsInAnyOrder("NotBlank", "NotBlank", "NotBlank")))

        then(userCommandUseCase).shouldHaveNoInteractions()
    }

    @ParameterizedTest
    @CsvSource(
        "bad-email, noah, password1, email, Email",
        "a@test.com, n, password1, nickname, Size",
        "a@test.com, bad!, password1, nickname, Pattern",
        "a@test.com, taken, password1, nickname, UniqueUserNickname",
        "a@test.com, noah, short, password, Size",
    )
    @DisplayName("회원가입 값이 규칙에 어긋나면 해당 필드와 규칙 이름을 돌려준다")
    fun rejectsInvalidSignUpFields(email: String, nickname: String, password: String, field: String, code: String) {
        given(userPersistencePort.existsByNickname("taken")).willReturn(true)

        signUp("""{"email":"$email","nickname":"$nickname","password":"$password"}""")
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.errors.length()").value(1))
            .andExpect(jsonPath("$.errors[0].field").value(field))
            .andExpect(jsonPath("$.errors[0].code").value(code))

        then(userCommandUseCase).shouldHaveNoInteractions()
    }

    @Test
    @DisplayName("프로필 응답 JSON 은 id, nickname, email, createdAt 만 담는다")
    fun writesProfileJson() {
        val publicId = UUID.randomUUID()
        given(userQueryUseCase.findProfileByPublicId(publicId)).willReturn(
            Optional.of(UserProfileResult(publicId, "noah", "a@test.com", LocalDateTime.of(2026, 1, 1, 9, 0))),
        )

        mockMvc.perform(get("/user/{publicId}/profile", publicId))
            .andExpect(status().isOk)
            .andExpect(
                content().json(
                    """{"id":"$publicId","nickname":"noah","email":"a@test.com","createdAt":"2026-01-01T00:00:00Z"}""",
                    JsonCompareMode.STRICT,
                ),
            )
    }

    @Test
    @DisplayName("닉네임과 가입 시각이 없는 회원도 프로필을 조회할 수 있다")
    fun writesProfileWithoutNickname() {
        val publicId = UUID.randomUUID()
        given(userQueryUseCase.findProfileByPublicId(publicId))
            .willReturn(Optional.of(UserProfileResult(publicId, null, "a@test.com", null)))

        mockMvc.perform(get("/user/{publicId}/profile", publicId))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.email").value("a@test.com"))
            .andExpect(jsonPath("$.nickname").isEmpty)
            .andExpect(jsonPath("$.createdAt").isEmpty)
    }

    @Test
    @DisplayName("X-User-Id 가 없거나 UUID 가 아니면 400 을 반환한다")
    fun rejectsInvalidUserIdHeader() {
        mockMvc.perform(patch("/user/me/profile").contentType(MediaType.APPLICATION_JSON).content("""{"nickname":"noah"}"""))
            .andExpect(status().isBadRequest)
        mockMvc.perform(get("/user/me/profile").header(HttpHeaderKey.USER_ID_VALUE, "not-uuid"))
            .andExpect(status().isBadRequest)
    }

    private fun signUp(body: String): ResultActions =
        mockMvc.perform(post("/user/sign-up").contentType(MediaType.APPLICATION_JSON).content(body))
}
