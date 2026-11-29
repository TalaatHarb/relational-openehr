package net.talaatharb.openehr.dto;

import java.time.LocalDateTime;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class HistoryDto {

    private String id;

    private String entryId;

    private String origin;

    private String periodValue;

    private String durationValue;

    private String ownerEntryType = "OBSERVATION";

    private LocalDateTime originUtc;

    private String originTimeStatus;
}
