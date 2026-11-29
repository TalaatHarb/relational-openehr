package net.talaatharb.openehr.service;

import java.time.LocalDateTime;

public record VisitSummary(String compositionId, String versionedObjectId, String versionUid,
        int revision, LocalDateTime startedAt) { }
