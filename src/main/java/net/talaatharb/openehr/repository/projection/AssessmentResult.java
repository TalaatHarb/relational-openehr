package net.talaatharb.openehr.repository.projection;

import java.time.LocalDateTime;

public record AssessmentResult(LocalDateTime time, String code, String label, String note, String canonicalPayload) {
}
