package net.talaatharb.openehr.service;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

final class VisitChecks {
    private VisitChecks() { }

    static String text(String value, String field, int maximum) {
        if (value == null || value.isBlank() || value.length() > maximum) {
            throw new VisitValidationException(field + " is required and must contain at most " + maximum + " characters");
        }
        return value;
    }

    static LocalDateTime utc(Instant time) {
        if (time == null || time.getNano() % 1000 != 0) {
            throw new VisitValidationException("Time must be present with at most microsecond precision");
        }
        try {
            LocalDateTime utc = LocalDateTime.ofInstant(time, ZoneOffset.UTC);
            if (utc.getYear() < 1 || utc.getYear() > 9999) {
                throw new VisitValidationException("Time must have a four-digit positive year");
            }
            return utc;
        } catch (DateTimeException exception) {
            throw new VisitValidationException("Time is outside the supported UTC range", exception);
        }
    }
}
