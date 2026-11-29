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
@Table(name = "oe_element")
public class ElementEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Column(name = "value_id", length = 36)
    private String valueId;

    @Column(name = "null_flavour_code", length = 64)
    private String nullFlavourCode;

    @Column(name = "null_flavour_value", length = 255)
    private String nullFlavourValue;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "null_reason")
    private String nullReason;
}
