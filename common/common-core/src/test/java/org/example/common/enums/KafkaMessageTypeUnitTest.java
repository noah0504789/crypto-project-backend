package org.example.common.enums;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class KafkaMessageTypeUnitTest {

    @Test
    @DisplayName("논리 이름은 서로 겹치지 않는다")
    void valuesAreUnique() {
        // when
        long distinct = Arrays.stream(KafkaMessageType.values())
                .map(KafkaMessageType::getValue)
                .distinct()
                .count();

        // then
        assertThat(distinct).isEqualTo(KafkaMessageType.values().length);
    }

    @Test
    @DisplayName("논리 이름은 소문자 점 구분에 버전 접미사를 붙인 형식이고 클래스 이름처럼 보이지 않는다")
    void valuesFollowNamingFormat() {
        // then
        assertThat(KafkaMessageType.values())
                .extracting(KafkaMessageType::getValue)
                .allMatch(value -> value.matches("[a-z][a-z-]*(\\.[a-z][a-z-]*)+\\.v[0-9]+"))
                .noneMatch(value -> value.startsWith("org."));
    }
}
