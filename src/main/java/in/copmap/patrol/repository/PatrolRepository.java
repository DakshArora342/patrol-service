package in.copmap.patrol.repository;

import java.util.List;

import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import in.copmap.patrol.domain.enums.PatrolStatus;
import in.copmap.patrol.domain.model.Patrol;

@Repository
public interface PatrolRepository extends MongoRepository<Patrol, String> {

    List<Patrol> findByStationCodeAndStatus(String stationCode, PatrolStatus status);

    List<Patrol> findByStationCode(String stationCode);
}