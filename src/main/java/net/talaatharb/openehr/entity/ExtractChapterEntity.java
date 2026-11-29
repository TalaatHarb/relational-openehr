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
@Table(name = "oe_extract_chapter")
public class ExtractChapterEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Column(name = "extract_id", length = 36, nullable = false)
    private String extractId;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "entity_identifier")
    private String entityIdentifier;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "canonical_payload", nullable = false)
    private String canonicalPayload;
}
