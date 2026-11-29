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
@Table(name = "oe_extract")
public class ExtractEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "request_id")
    private String requestId;

    @Column(name = "time_created", length = 64, nullable = false)
    private String timeCreated;

    @Column(name = "system_id", length = 255, nullable = false)
    private String systemId;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "specification")
    private String specification;

    @Column(name = "sequence_nr", nullable = false)
    private Integer sequenceNr = 1;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "canonical_payload", nullable = false)
    private String canonicalPayload;
}
