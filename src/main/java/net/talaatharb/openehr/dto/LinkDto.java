package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class LinkDto {

    private String id;

    private String sourceId;

    private String meaning;

    private String typeValue;

    private String targetUri;
}
