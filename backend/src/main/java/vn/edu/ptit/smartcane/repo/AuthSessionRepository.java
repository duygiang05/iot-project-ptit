package vn.edu.ptit.smartcane.repo;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.edu.ptit.smartcane.model.AuthSession;

public interface AuthSessionRepository extends JpaRepository<AuthSession, String> {
    Optional<AuthSession> findByRefreshHash(String refreshHash);
}
