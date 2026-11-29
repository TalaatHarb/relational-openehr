package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class PartyIdentityDto {

    private String id;

    private String partyId;

    private String detailsId;
}
