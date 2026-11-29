package net.talaatharb.openehr.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "oe_capability")
public class CapabilityEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Column(name = "role_id", length = 36, nullable = false)
    private String roleId;

    @Column(name = "credentials_id", length = 36, nullable = false)
    private String credentialsId;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "time_validity")
    private String timeValidity;

    @Generated(event = EventType.INSERT)
    @Column(name = "owner_party_type", length = 32, nullable = false, insertable = false, updatable = false)
    private String ownerPartyType = "ROLE";
}
