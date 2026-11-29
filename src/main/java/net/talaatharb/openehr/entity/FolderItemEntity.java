package net.talaatharb.openehr.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "oe_folder_item")
@IdClass(FolderItemId.class)
public class FolderItemEntity {

    @Id
    @Column(name = "folder_id", length = 36, nullable = false)
    private String folderId;

    @Id
    @Column(name = "ordinal", nullable = false)
    private Integer ordinal;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "item_ref", nullable = false)
    private String itemRef;
}
