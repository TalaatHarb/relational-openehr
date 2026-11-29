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
@Table(name = "oe_attestation")
public class AttestationEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Column(name = "version_id", length = 36, nullable = false)
    private String versionId;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "audit", nullable = false)
    private String audit;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "reason", nullable = false)
    private String reason;

    @Column(name = "is_pending", nullable = false)
    private Boolean isPending;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "attested_view")
    private String attestedView;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "proof")
    private String proof;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "items")
    private String items;
}
