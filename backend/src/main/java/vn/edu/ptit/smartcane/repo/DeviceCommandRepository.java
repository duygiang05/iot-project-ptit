package vn.edu.ptit.smartcane.repo;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.edu.ptit.smartcane.model.DeviceCommandRecord;

public interface DeviceCommandRepository extends JpaRepository<DeviceCommandRecord, String> {
    List<DeviceCommandRecord> findByStateIn(List<String> states);
}
