package in.copmap.patrol.repository;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import in.copmap.patrol.domain.model.TelemetryEvent;

@Repository
public interface TelemetryRepository extends MongoRepository<TelemetryEvent, String> {

    boolean existsByOfficerIdAndDeviceTimestamp(String officerId, Instant deviceTimestamp);

    Page<TelemetryEvent> findByOfficerIdAndPatrolIdOrderByDeviceTimestampAsc(
        String officerId, String patrolId, Pageable pageable);

    List<TelemetryEvent> findByPatrolIdOrderByDeviceTimestampAsc(String patrolId);

    long countByPatrolIdAndOfflineSynced(String patrolId, boolean offlineSynced);
}