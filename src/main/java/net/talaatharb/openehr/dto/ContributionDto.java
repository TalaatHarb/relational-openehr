package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class ContributionDto {

    private String id;

    private String uidValue;

    private String ehrId;

    private String audit;
}
