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
@Table(name = "oe_link")
public class LinkEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Column(name = "source_id", length = 36, nullable = false)
    private String sourceId;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "meaning", nullable = false)
    private String meaning;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "type_value", nullable = false)
    private String typeValue;

    @Column(name = "target_uri", length = 2048, nullable = false)
    private String targetUri;
}
