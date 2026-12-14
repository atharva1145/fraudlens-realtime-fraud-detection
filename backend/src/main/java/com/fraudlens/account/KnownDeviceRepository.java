package com.fraudlens.account;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KnownDeviceRepository extends JpaRepository<KnownDevice, Long> {
    List<KnownDevice> findByAccountNumberOrderByLastSeenAtDesc(String accountNumber);
    Optional<KnownDevice> findByAccountNumberAndDeviceId(String accountNumber, String deviceId);
    boolean existsByAccountNumberAndDeviceIdAndTrustedTrue(String accountNumber, String deviceId);
}
