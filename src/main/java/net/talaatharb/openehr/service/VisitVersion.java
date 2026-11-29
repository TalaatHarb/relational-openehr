package net.talaatharb.openehr.service;

public record VisitVersion(String compositionId, String versionedObjectId, String versionUid, int revision) { }
