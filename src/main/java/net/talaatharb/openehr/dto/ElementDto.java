package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class ElementDto {

    private String id;

    private String valueId;

    private String nullFlavourCode;

    private String nullFlavourValue;

    private String nullReason;
}
