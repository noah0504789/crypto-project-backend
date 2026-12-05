package org.example.chat.chatmessage.adapter.in.grpc.exception;

public class ChatMessageGrpcCancelledException extends ChatMessageGrpcException {

    public ChatMessageGrpcCancelledException(String message) {
        super(message);
    }
}
