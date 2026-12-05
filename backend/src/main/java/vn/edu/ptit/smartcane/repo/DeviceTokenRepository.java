package vn.edu.ptit.smartcane.repo;

import java.util.List;
import java.util.Optional;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.edu.ptit.smartcane.model.DeviceTokenRecord;

public interface DeviceTokenRepository extends JpaRepository<DeviceTokenRecord, String> {
    List<DeviceTokenRecord> findByUserIdAndEnabledTrue(Long userId);
    List<DeviceTokenRecord> findByUserId(Long userId);
    Optional<DeviceTokenRecord> findByTokenHash(String tokenHash);
    @Modifying
    @Query("update DeviceTokenRecord t set t.enabled=false, t.updatedAt=:now " +
            "where t.installationId=:installationId and t.tokenHash=:tokenHash and t.enabled=true")
    int disableIfTokenMatches(@Param("installationId") String installationId,
            @Param("tokenHash") String tokenHash, @Param("now") Instant now);
}
