package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class TemplateDto {

    private String templateKey;

    private String templateId;

    private String templateVersion;

    private String rootArchetypeId;

    private String format;

    private String definition;
}
