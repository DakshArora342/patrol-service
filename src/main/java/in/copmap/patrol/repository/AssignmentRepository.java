package in.copmap.patrol.repository;

import java.util.List;

import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import in.copmap.patrol.domain.model.Assignment;

@Repository
public interface AssignmentRepository extends MongoRepository<Assignment, String> {

    boolean existsByOfficerIdAndStatus(String officerId, Assignment.AssignmentStatus status);

    List<Assignment> findByPatrolIdAndStatus(String patrolId, Assignment.AssignmentStatus status);

    List<Assignment> findByPatrolId(String patrolId);

    List<Assignment> findByOfficerId(String officerId);
}