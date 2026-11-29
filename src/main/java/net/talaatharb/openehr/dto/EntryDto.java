package net.talaatharb.openehr.dto;

import java.time.LocalDateTime;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class EntryDto {

    private String id;

    private String compositionId;

    private String entryType;

    private String language;

    private String encoding;

    private String subject;

    private String provider;

    private String workflowId;

    private String guidelineId;

    private String narrative;

    private String expiryTime;

    private String workflowDefinition;

    private String actionTime;

    private String ismTransition;

    private String instructionDetails;

    private LocalDateTime actionTimeUtc;

    private String actionTimeStatus;
}
