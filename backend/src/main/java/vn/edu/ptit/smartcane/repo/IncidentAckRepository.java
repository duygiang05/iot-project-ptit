package vn.edu.ptit.smartcane.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.edu.ptit.smartcane.model.IncidentAckRecord;

public interface IncidentAckRepository extends JpaRepository<IncidentAckRecord, String> {}
