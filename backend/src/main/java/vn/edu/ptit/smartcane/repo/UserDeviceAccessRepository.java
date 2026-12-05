package vn.edu.ptit.smartcane.repo;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.edu.ptit.smartcane.model.UserDeviceAccess;

public interface UserDeviceAccessRepository extends JpaRepository<UserDeviceAccess, Long> {
    Optional<UserDeviceAccess> findByUserIdAndDeviceId(Long userId, String deviceId);
    List<UserDeviceAccess> findByUserId(Long userId);
    List<UserDeviceAccess> findByDeviceIdAndRoleIn(String deviceId, List<String> roles);
}
