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
@Table(name = "oe_versioned_object")
public class VersionedObjectEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Column(name = "uid_value", length = 255, nullable = false)
    private String uidValue;

    @Column(name = "ehr_id", length = 36)
    private String ehrId;

    @Column(name = "object_type", length = 64, nullable = false)
    private String objectType;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "owner_ref", nullable = false)
    private String ownerRef;

    @Column(name = "time_created", length = 64, nullable = false)
    private String timeCreated;
}
