package net.talaatharb.openehr.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "oe_ehr")
public class EhrEntity {

    @Id
    @Column(name = "ehr_id", length = 36, nullable = false)
    private String ehrId;

    @Column(name = "uid_value", length = 255, nullable = false)
    private String uidValue;

    @Column(name = "system_id", length = 255, nullable = false)
    private String systemId;

    @Column(name = "time_created", length = 64, nullable = false)
    private String timeCreated;
}
