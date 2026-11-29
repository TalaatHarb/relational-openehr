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
@Table(name = "oe_composition")
public class CompositionEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Column(name = "ehr_id", length = 36, nullable = false)
    private String ehrId;

    @Column(name = "language", length = 32, nullable = false)
    private String language;

    @Column(name = "territory", length = 32, nullable = false)
    private String territory;

    @Column(name = "category_code", length = 64, nullable = false)
    private String categoryCode;

    @Column(name = "category_value", length = 255, nullable = false)
    private String categoryValue;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "composer", nullable = false)
    private String composer;

    @Generated(event = EventType.INSERT)
    @Column(name = "rm_type", length = 64, nullable = false, insertable = false, updatable = false)
    private String rmType = "COMPOSITION";
}
