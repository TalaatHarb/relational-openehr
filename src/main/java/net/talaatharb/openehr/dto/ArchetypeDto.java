package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class ArchetypeDto {

    private String archetypeId;

    private String rmType;

    private String rmVersion;

    private String adlVersion;

    private String originalLanguage;

    private String concept;

    private String definition;

    private String sourceUri;
}
