package net.talaatharb.openehr.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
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
@Table(name = "oe_extract_content")
public class ExtractContentEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Column(name = "chapter_id", length = 36, nullable = false)
    private String chapterId;

    @Column(name = "content_type", length = 64, nullable = false)
    private String contentType;

    @Column(name = "versioned_object_id", length = 36)
    private String versionedObjectId;

    @Column(name = "ordinal", nullable = false)
    private Integer ordinal;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "canonical_payload", nullable = false)
    private String canonicalPayload;
}
