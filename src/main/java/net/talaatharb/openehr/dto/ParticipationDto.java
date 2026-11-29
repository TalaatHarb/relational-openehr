package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class ParticipationDto {

    private String id;

    private String entryId;

    private String contextId;

    private String performer;

    private String functionValue;

    private String modeValue;

    private String timeInterval;

    private Integer ordinal = 0;
}
