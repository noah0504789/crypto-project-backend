package org.example.user.role.domain.model

import org.example.common.enums.RoleKey

enum class RoleEnum {
    USER, ADMIN;

    fun getName(): String = RoleKey.PREFIX.value() + name
}
