package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class ExtractContentDto {

    private String id;

    private String chapterId;

    private String contentType;

    private String versionedObjectId;

    private Integer ordinal;

    private String canonicalPayload;
}
