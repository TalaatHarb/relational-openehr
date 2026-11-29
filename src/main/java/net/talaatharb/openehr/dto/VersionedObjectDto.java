package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class VersionedObjectDto {

    private String id;

    private String uidValue;

    private String ehrId;

    private String objectType;

    private String ownerRef;

    private String timeCreated;
}
