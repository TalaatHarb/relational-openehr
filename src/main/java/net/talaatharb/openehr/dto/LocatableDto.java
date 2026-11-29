package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class LocatableDto {

    private String id;

    private String parentId;

    private String ehrId;

    private String rmType;

    private String archetypeNodeId;

    private String nameValue;

    private String namePayload;

    private String uidValue;

    private String archetypeId;

    private String templateKey;

    private String rmVersion;

    private String attributeName;

    private Integer ordinal = 0;

    private String archetypePath;

    private String feederAudit;

    private String rmPayload;

    private String rootId;
}
