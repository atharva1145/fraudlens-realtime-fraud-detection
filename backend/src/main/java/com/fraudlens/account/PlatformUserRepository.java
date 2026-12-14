package com.fraudlens.account;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlatformUserRepository extends JpaRepository<PlatformUser, Long> {
    Optional<PlatformUser> findByUserId(String userId);
    Optional<PlatformUser> findByEmail(String email);
    boolean existsByUserId(String userId);
}
