package org.example.common.id;

import org.bson.types.ObjectId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ObjectIdGeneratorUnitTest {

    private final ObjectIdGenerator sut = new ObjectIdGenerator();

    @Test
    @DisplayName("generate 는 부를 때마다 다른 ObjectId 를 만든다")
    void generateIsRandom() {
        assertThat(sut.generate()).isNotEqualTo(sut.generate());
        assertThat(ObjectId.isValid(sut.generate())).isTrue();
    }

    @Test
    @DisplayName("generateFrom 은 같은 seed 면 같은 ObjectId, 다른 seed 면 다른 ObjectId 를 만든다")
    void generateFromIsDeterministic() {
        String first = sut.generateFrom("seed-1");

        assertThat(sut.generateFrom("seed-1")).isEqualTo(first);
        assertThat(sut.generateFrom("seed-2")).isNotEqualTo(first);
        assertThat(ObjectId.isValid(first)).isTrue();
    }
}
