package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class CapabilityDto {

    private String id;

    private String roleId;

    private String credentialsId;

    private String timeValidity;

    private String ownerPartyType = "ROLE";
}
