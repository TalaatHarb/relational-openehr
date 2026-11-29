package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class ActivityDto {

    private String id;

    private String instructionId;

    private String timing;

    private String actionArchetypeId;

    private String ownerEntryType = "INSTRUCTION";
}
