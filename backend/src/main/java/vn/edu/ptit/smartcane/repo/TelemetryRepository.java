package vn.edu.ptit.smartcane.repo;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import vn.edu.ptit.smartcane.model.TelemetryRecord;

public interface TelemetryRepository extends JpaRepository<TelemetryRecord, Long> {
    List<TelemetryRecord> findByDeviceIdOrderByReceivedAtDesc(String deviceId, Pageable pageable);
    List<TelemetryRecord> findByDeviceIdAndLatitudeIsNotNullAndLongitudeIsNotNullOrderByReceivedAtDesc(
            String deviceId, Pageable pageable);
    List<TelemetryRecord> findByDeviceIdAndBootIdAndSeqIsNotNullOrderBySeqDesc(
            String deviceId, String bootId, Pageable pageable);
    @Query("select t from TelemetryRecord t where t.deviceId = :deviceId and t.latitude is not null " +
           "and t.longitude is not null order by coalesce(t.locationTimestamp, t.deviceTimestamp, t.receivedAt) desc, t.receivedAt desc")
    List<TelemetryRecord> findBestLocation(String deviceId, Pageable pageable);

    List<TelemetryRecord> findByDeviceIdAndReceivedAtBetweenOrderByReceivedAtDesc(
            String deviceId, Instant from, Instant to, Pageable pageable);
    List<TelemetryRecord> findByDeviceIdAndReceivedAtBetweenAndLatitudeIsNotNullAndLongitudeIsNotNullOrderByReceivedAtDesc(
            String deviceId, Instant from, Instant to, Pageable pageable);
}
