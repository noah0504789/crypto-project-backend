package org.example.chat.chatmessage.adapter.in.grpc.exception;

import org.example.common.exception.InfrastructureException;

public abstract class ChatMessageGrpcException extends InfrastructureException {

    protected ChatMessageGrpcException(String message) {
        super(message);
    }
}
