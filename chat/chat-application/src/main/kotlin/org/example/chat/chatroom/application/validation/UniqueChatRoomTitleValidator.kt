package org.example.chat.chatroom.application.validation

import jakarta.validation.ConstraintValidator
import jakarta.validation.ConstraintValidatorContext
import org.example.chat.chatroom.application.port.`in`.ChatRoomQueryUseCase
import org.springframework.stereotype.Component

@Component
class UniqueChatRoomTitleValidator(
    private val chatRoomQueryUseCase: ChatRoomQueryUseCase,
) : ConstraintValidator<UniqueChatRoomTitle, String> {

    override fun isValid(title: String?, context: ConstraintValidatorContext): Boolean {
        if (title.isNullOrBlank() || !chatRoomQueryUseCase.existsByTitle(title)) {
            return true
        }

        context.disableDefaultConstraintViolation()
        context.buildConstraintViolationWithTemplate(context.defaultConstraintMessageTemplate)
            .addPropertyNode("title")
            .addConstraintViolation()

        return false
    }
}
