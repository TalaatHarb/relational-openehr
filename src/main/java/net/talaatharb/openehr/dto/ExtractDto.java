package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class ExtractDto {

    private String id;

    private String requestId;

    private String timeCreated;

    private String systemId;

    private String specification;

    private Integer sequenceNr = 1;

    private String canonicalPayload;
}
