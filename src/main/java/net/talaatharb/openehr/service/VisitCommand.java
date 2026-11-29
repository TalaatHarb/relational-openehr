package net.talaatharb.openehr.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record VisitCommand(String ehrId, String templateKey, Instant time, String language,
        String territory, String composer, String location, List<Measurement> measurements, Assessment assessment) {

    public VisitCommand {
        if (measurements != null) {
            if (measurements.stream().anyMatch(java.util.Objects::isNull)) {
                throw new VisitValidationException("Measurements must not contain null entries");
            }
            measurements = List.copyOf(measurements);
        }
    }

    public record TemplatePayload(String templateKey, String canonicalPayload) { }

    public record Measurement(String archetypeId, String nodeId, String label, BigDecimal magnitude,
            String units, Instant time, TemplatePayload payload) { }

    public record Assessment(String archetypeId, String diagnosisNodeId, String noteNodeId,
            String terminologyId, String code, String label, String note, TemplatePayload payload) { }
}
