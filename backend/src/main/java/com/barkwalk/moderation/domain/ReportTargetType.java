package com.barkwalk.moderation.domain;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

// Types de cible acceptés pour un signalement.
public enum ReportTargetType {
    USER,
    CONVERSATION,
    WALK,
    WALK_PHOTO,
    REVIEW,
    MESSAGE,
    DOG,
    PROFILE;

    public static ReportTargetType parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown report target type");
        }
        try {
            return ReportTargetType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown report target type");
        }
    }
}
