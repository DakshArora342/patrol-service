package in.copmap.patrol.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import in.copmap.patrol.domain.model.Officer;

@Repository
public interface OfficerRepository extends MongoRepository<Officer, String> {

    Optional<Officer> findByBadgeNumber(String badgeNumber);

    List<Officer> findByStationCodeAndActive(String stationCode, boolean active);
}