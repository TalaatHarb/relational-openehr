package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class EhrDto {

    private String ehrId;

    private String uidValue;

    private String systemId;

    private String timeCreated;
}
