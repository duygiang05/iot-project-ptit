package vn.edu.ptit.smartcane.repo;

import java.util.List;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.edu.ptit.smartcane.model.NotificationOutboxRecord;

public interface NotificationOutboxRepository extends JpaRepository<NotificationOutboxRecord, String> {
    List<NotificationOutboxRecord> findByState(String state);
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update NotificationOutboxRecord o set o.state='MATERIALIZING', o.updatedAt=:now " +
            "where o.eventId=:id and o.state='PENDING' and o.nextAttemptAt<=:now")
    int claimForMaterialization(@Param("id") String id, @Param("now") Instant now);
}
