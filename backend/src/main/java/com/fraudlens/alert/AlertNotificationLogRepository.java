package com.fraudlens.alert;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AlertNotificationLogRepository extends JpaRepository<AlertNotificationLog, Long> {
    List<AlertNotificationLog> findTop100ByOrderByCreatedAtDesc();
    List<AlertNotificationLog> findByAlertIdOrderByCreatedAtDesc(String alertId);
}
