package net.talaatharb.openehr.service;

public class VisitValidationException extends IllegalArgumentException {
    public VisitValidationException(String message) {
        super(message);
    }

    public VisitValidationException(String message, Throwable cause) {
        super(message, cause);
    }
}
