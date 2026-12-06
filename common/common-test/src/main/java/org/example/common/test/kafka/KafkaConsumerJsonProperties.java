package org.example.common.test.kafka;

import org.example.common.test.smoke.SmokeConfigRepo;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.FileSystemResource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 실제 {@code git-config-repo/dynamic/<서비스>.yml}의 binder consumer-properties 에서 JSON 역직렬화 설정을 읽는다.
 * 테스트가 설정 사본이 아니라 배포되는 값으로 {@code JsonDeserializer}를 구성하게 하려는 것이다.
 */
public final class KafkaConsumerJsonProperties {

    public static final String TRUSTED_PACKAGES = "spring.json.trusted.packages";
    public static final String TYPE_MAPPING = "spring.json.type.mapping";

    private static final String CONSUMER_PROPERTIES_PREFIX = "spring.cloud.stream.kafka.binder.consumer-properties.";

    private KafkaConsumerJsonProperties() {
    }

    public static Map<String, Object> load(String serviceConfigName) {
        SmokeConfigRepo.ensure();
        Path file = Path.of(System.getProperty(SmokeConfigRepo.PROPERTY), "dynamic", serviceConfigName + ".yml");

        List<PropertySource<?>> sources;
        try {
            sources = new YamlPropertySourceLoader().load(file.toString(), new FileSystemResource(file));
        } catch (IOException e) {
            throw new UncheckedIOException("설정 파일을 읽지 못했다: " + file, e);
        }

        Map<String, Object> properties = new HashMap<>();
        for (String key : List.of(TRUSTED_PACKAGES, TYPE_MAPPING)) {
            Object value = sources.stream()
                    .map(source -> source.getProperty(CONSUMER_PROPERTIES_PREFIX + key))
                    .filter(found -> found != null)
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException(file + " 에 " + key + " 가 없다"));
            properties.put(key, value.toString());
        }
        return properties;
    }
}
