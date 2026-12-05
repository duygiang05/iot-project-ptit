package vn.edu.ptit.smartcane.repo;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.edu.ptit.smartcane.model.NotificationDeliveryRecord;

public interface NotificationDeliveryRepository extends JpaRepository<NotificationDeliveryRecord, String> {
    List<NotificationDeliveryRecord> findByStateIn(Collection<String> states);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update NotificationDeliveryRecord d set d.state='LEASED', d.leaseId=:leaseId, " +
            "d.leaseUntil=:until, d.updatedAt=:now, d.attempts=d.attempts+1 " +
            "where d.id=:id and d.attempts<5 and " +
            "((d.state='PENDING' and d.nextAttemptAt<=:now) or " +
            "(d.state='LEASED' and d.leaseUntil<=:now))")
    int claim(@Param("id") String id, @Param("leaseId") String leaseId,
            @Param("now") Instant now, @Param("until") Instant until);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update NotificationDeliveryRecord d set d.state=:state, d.leaseId=null, " +
            "d.leaseUntil=null, d.nextAttemptAt=:next, d.updatedAt=:now " +
            "where d.id=:id and d.state='LEASED' and d.leaseId=:leaseId")
    int finish(@Param("id") String id, @Param("leaseId") String leaseId,
            @Param("state") String state, @Param("next") Instant next, @Param("now") Instant now);

    @Modifying
    @Query("update NotificationDeliveryRecord d set d.state='FAILED', d.leaseId=null, " +
            "d.leaseUntil=null, d.updatedAt=:now where d.state='LEASED' " +
            "and d.leaseUntil<=:now and d.attempts>=5")
    int expireAtLimit(@Param("now") Instant now);
}
