package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class FolderItemDto {

    private String folderId;

    private Integer ordinal;

    private String itemRef;
}
