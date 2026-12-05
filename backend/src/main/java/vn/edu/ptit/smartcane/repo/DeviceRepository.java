package vn.edu.ptit.smartcane.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.edu.ptit.smartcane.model.DeviceRecord;

public interface DeviceRepository extends JpaRepository<DeviceRecord, String> {}
