package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class AttestationDto {

    private String id;

    private String versionId;

    private String audit;

    private String reason;

    private Boolean isPending;

    private String attestedView;

    private String proof;

    private String items;
}
