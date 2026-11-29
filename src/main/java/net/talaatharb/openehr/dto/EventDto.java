package net.talaatharb.openehr.dto;

import java.time.LocalDateTime;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class EventDto {

    private String id;

    private String historyId;

    private String eventType;

    private String timeValue;

    private String widthValue;

    private String mathFunction;

    private Integer sampleCount;

    private LocalDateTime eventTimeUtc;

    private String eventTimeStatus;
}
