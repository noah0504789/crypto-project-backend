package org.example.chat.chatmessage.adapter.`in`.grpc.exception

import org.example.common.exception.InfrastructureException

abstract class ChatMessageGrpcException protected constructor(message: String) : InfrastructureException(message)
