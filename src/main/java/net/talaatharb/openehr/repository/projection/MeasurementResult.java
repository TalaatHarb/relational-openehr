package net.talaatharb.openehr.repository.projection;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record MeasurementResult(LocalDateTime time, BigDecimal magnitude, String units, String canonicalPayload) {
}
