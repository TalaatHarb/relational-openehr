package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class EhrStatusDto {

    private String id;

    private String ehrId;

    private String subject;

    private Boolean isQueryable;

    private Boolean isModifiable;

    private String rmType = "EHR_STATUS";
}
