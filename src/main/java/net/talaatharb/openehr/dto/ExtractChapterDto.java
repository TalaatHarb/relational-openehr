package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class ExtractChapterDto {

    private String id;

    private String extractId;

    private String entityIdentifier;

    private String canonicalPayload;
}
