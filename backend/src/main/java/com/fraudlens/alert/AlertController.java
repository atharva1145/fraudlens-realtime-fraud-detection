package com.fraudlens.alert;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1/alerts")
public class AlertController {

    private final AlertService alertService;

    public AlertController(AlertService alertService) {
        this.alertService = alertService;
    }

    @GetMapping
    public List<FraudAlert> listAlerts(@RequestParam(required = false) AlertStatus status) {
        return alertService.listAlerts(status);
    }

    @GetMapping("/notifications")
    public List<AlertNotificationLog> listNotificationLogs() {
        return alertService.listNotificationLogs();
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamAlerts() {
        return alertService.subscribe();
    }

    @PatchMapping("/{alertId}/status")
    public FraudAlert updateAlertStatus(
            @PathVariable String alertId,
            @Valid @RequestBody UpdateAlertStatusRequest request) {
        return alertService.updateStatus(alertId, request.status(), request.actor(), request.notes());
    }

    public record UpdateAlertStatusRequest(
            @NotNull AlertStatus status,
            String actor,
            String notes
    ) {
    }
}
