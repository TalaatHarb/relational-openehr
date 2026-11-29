package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class VersionDto {

    private String id;

    private String versionedObjectId;

    private String versionUid;

    private String versionType;

    private String precedingVersionUid;

    private String contributionId;

    private String dataId;

    private String lifecycleStateCode;

    private String commitAudit;

    private String canonicalPayload;

    private Integer revision;
}
