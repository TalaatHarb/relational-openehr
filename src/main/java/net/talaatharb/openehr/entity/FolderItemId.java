package net.talaatharb.openehr.entity;

import java.io.Serializable;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class FolderItemId implements Serializable {

    private static final long serialVersionUID = 1L;

    private String folderId;

    private Integer ordinal;
}
