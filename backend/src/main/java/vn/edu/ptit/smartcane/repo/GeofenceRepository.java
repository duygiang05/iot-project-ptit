package vn.edu.ptit.smartcane.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.edu.ptit.smartcane.model.GeofenceRecord;

public interface GeofenceRepository extends JpaRepository<GeofenceRecord, String> {}
