package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class CompositionDto {

    private String id;

    private String ehrId;

    private String language;

    private String territory;

    private String categoryCode;

    private String categoryValue;

    private String composer;

    private String rmType = "COMPOSITION";
}
