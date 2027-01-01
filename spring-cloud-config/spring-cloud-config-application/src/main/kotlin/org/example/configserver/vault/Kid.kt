package org.example.configserver.vault

internal fun kidOf(keyName: String, keyVersion: String): String = "$keyName:$keyVersion"
