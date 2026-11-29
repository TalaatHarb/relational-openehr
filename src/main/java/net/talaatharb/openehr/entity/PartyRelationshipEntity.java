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
@Table(name = "oe_party_relationship")
public class PartyRelationshipEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Column(name = "source_party_id", length = 36, nullable = false)
    private String sourcePartyId;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "target_ref", nullable = false)
    private String targetRef;

    @Column(name = "target_party_id", length = 36)
    private String targetPartyId;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "time_validity")
    private String timeValidity;
}
