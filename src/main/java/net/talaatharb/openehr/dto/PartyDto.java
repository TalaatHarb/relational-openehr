package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class PartyDto {

    private String id;

    private String partyType;

    private String typeValue;

    private String languages;

    private String roles;

    private String performerRef;

    private String timeValidity;

    private String reverseRelationships;
}
