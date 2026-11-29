package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class PartyRelationshipDto {

    private String id;

    private String sourcePartyId;

    private String targetRef;

    private String targetPartyId;

    private String timeValidity;
}
