package org.example.common.id;

import org.bson.types.ObjectId;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

@Component
public class ObjectIdGenerator {

    private static final int OBJECT_ID_BYTES = 12;

    public String generate() {
        return new ObjectId().toHexString();
    }

    /**
     * 같은 seed 면 항상 같은 ObjectId 를 돌려준다. 재처리돼도 같은 문서가 되어야 하는 ID 에 쓴다.
     * 앞 4바이트가 생성 시각이 아니므로 시각으로 읽지 않는다.
     */
    public String generateFrom(String seed) {
        byte[] digest = sha256().digest(seed.getBytes(StandardCharsets.UTF_8));
        return new ObjectId(Arrays.copyOf(digest, OBJECT_ID_BYTES)).toHexString();
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
