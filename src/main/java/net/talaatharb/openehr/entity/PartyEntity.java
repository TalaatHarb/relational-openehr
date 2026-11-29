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
@Table(name = "oe_party")
public class PartyEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Column(name = "party_type", length = 32, nullable = false)
    private String partyType;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "type_value", nullable = false)
    private String typeValue;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "languages")
    private String languages;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "roles")
    private String roles;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "performer_ref")
    private String performerRef;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "time_validity")
    private String timeValidity;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "reverse_relationships")
    private String reverseRelationships;
}
