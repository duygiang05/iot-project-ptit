package vn.edu.ptit.smartcane.api;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import vn.edu.ptit.smartcane.model.TelemetryRecord;
import vn.edu.ptit.smartcane.repo.IncidentRepository;
import vn.edu.ptit.smartcane.repo.TelemetryRepository;

class ReadApiLocationTest {
    private final TelemetryRepository telemetry = mock(TelemetryRepository.class);
    private final ReadApi api = new ReadApi(telemetry, mock(IncidentRepository.class));

    @Test void realV5WithoutMeasurementTimeIsNotFreshenedByReceipt() {
        var row = new TelemetryRecord("cane-connect-01", Instant.now());
        row.schemaVersion = 5;
        row.simulated = false;
        row.locationSource = "GNSS";
        row.latitude = 21.0;
        row.longitude = 105.0;
        when(telemetry.findBestLocation(eq("cane-connect-01"), any())).thenReturn(List.of(row));
        var location = api.latestLocation("cane-connect-01");
        assertEquals("LAST_KNOWN", location.get("source"));
        assertNull(location.get("location_timestamp"));
        assertNull(location.get("age_ms"));
    }

    @Test void measuredRealV5FixKeepsGnssSource() {
        var row = new TelemetryRecord("cane-connect-01", Instant.now());
        row.schemaVersion = 5;
        row.simulated = false;
        row.locationSource = "GNSS";
        row.locationTimestamp = Instant.now().minusSeconds(2);
        row.latitude = 21.0;
        row.longitude = 105.0;
        when(telemetry.findBestLocation(eq("cane-connect-01"), any())).thenReturn(List.of(row));
        assertEquals("GNSS", api.latestLocation("cane-connect-01").get("source"));
    }
}
