package net.talaatharb.openehr.dto;

import java.time.LocalDateTime;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class EventContextDto {

    private String id;

    private String compositionId;

    private String startTime;

    private String endTime;

    private String location;

    private String settingCode;

    private String settingValue;

    private String healthCareFacility;

    private String otherContext;

    private LocalDateTime startTimeUtc;

    private String startTimeStatus;

    private LocalDateTime endTimeUtc;

    private String endTimeStatus;
}
