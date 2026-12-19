package com.barkwalk.config;

import com.barkwalk.user.service.RetentionPurgeService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// Purge quotidienne des durées de conservation RGPD.
@Component
public class RetentionPurgeJob {
    private final RetentionPurgeService retentionPurgeService;
    private final RetentionProperties retentionProperties;

    public RetentionPurgeJob(RetentionPurgeService retentionPurgeService, RetentionProperties retentionProperties) {
        this.retentionPurgeService = retentionPurgeService;
        this.retentionProperties = retentionProperties;
    }

    @Scheduled(cron = "0 15 3 * * *")
    public void run() {
        if (!retentionProperties.isEnabled()) {
            return;
        }
        retentionPurgeService.purge();
    }
}
