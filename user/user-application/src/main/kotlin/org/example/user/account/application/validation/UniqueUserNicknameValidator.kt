package org.example.user.account.application.validation

import jakarta.validation.ConstraintValidator
import jakarta.validation.ConstraintValidatorContext
import org.example.user.account.application.port.out.UserPersistencePort
import org.springframework.stereotype.Component

@Component
class UniqueUserNicknameValidator(
    private val userPersistencePort: UserPersistencePort,
) : ConstraintValidator<UniqueUserNickname, String> {

    override fun isValid(nickname: String?, context: ConstraintValidatorContext?): Boolean =
        nickname.isNullOrBlank() || !userPersistencePort.existsByNickname(nickname)
}
