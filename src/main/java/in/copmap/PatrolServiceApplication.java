package in.copmap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.mongodb.config.EnableMongoAuditing;

@SpringBootApplication
@EnableMongoAuditing  // enables @CreatedDate / @LastModifiedDate on documents
public class PatrolServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(PatrolServiceApplication.class, args);
    }
}