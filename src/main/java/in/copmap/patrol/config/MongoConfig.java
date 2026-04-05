package in.copmap.patrol.config;

import java.time.Duration;

import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.IndexOperations;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Configuration
@RequiredArgsConstructor
public class MongoConfig {

    private final MongoTemplate mongoTemplate;

    @Bean
    CommandLineRunner ensureMongoIndexes() {
        return args -> {
            log.info("Ensuring MongoDB indexes...");

            // ── telemetry_events ──────────────────────────────────────────────
            IndexOperations telemetryOps = mongoTemplate.indexOps("telemetry_events");

            // TTL: automatically delete events older than 90 days.
            telemetryOps.ensureIndex(
                new Index()
                    .on("serverReceivedAt", Sort.Direction.ASC)
                    .expire(Duration.ofDays(90))
                    .named("telemetry_ttl_90d")
            );

            log.info("MongoDB indexes verified.");
        };
    }
}