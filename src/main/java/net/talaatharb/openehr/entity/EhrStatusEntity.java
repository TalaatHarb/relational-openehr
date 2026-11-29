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
@Table(name = "oe_ehr_status")
public class EhrStatusEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Column(name = "ehr_id", length = 36, nullable = false)
    private String ehrId;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "subject", nullable = false)
    private String subject;

    @Column(name = "is_queryable", nullable = false)
    private Boolean isQueryable;

    @Column(name = "is_modifiable", nullable = false)
    private Boolean isModifiable;

    @Generated(event = EventType.INSERT)
    @Column(name = "rm_type", length = 64, nullable = false, insertable = false, updatable = false)
    private String rmType = "EHR_STATUS";
}
