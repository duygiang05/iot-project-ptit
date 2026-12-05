package vn.edu.ptit.smartcane.repo;
import vn.edu.ptit.smartcane.model.IncidentRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;
import java.util.List;
import java.util.Optional;
public interface IncidentRepository extends JpaRepository<IncidentRecord,Long> {
 boolean existsByEventId(String eventId);
 Optional<IncidentRecord> findByEventId(String eventId);
 List<IncidentRecord> findByDeviceIdOrderByReceivedAtDesc(String deviceId,Pageable page);
}
