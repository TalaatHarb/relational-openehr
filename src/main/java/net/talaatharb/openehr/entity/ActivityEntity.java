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
@Table(name = "oe_activity")
public class ActivityEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Column(name = "instruction_id", length = 36, nullable = false)
    private String instructionId;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "timing", nullable = false)
    private String timing;

    @Column(name = "action_archetype_id", length = 255, nullable = false)
    private String actionArchetypeId;

    @Generated(event = EventType.INSERT)
    @Column(name = "owner_entry_type", length = 32, nullable = false, insertable = false, updatable = false)
    private String ownerEntryType = "INSTRUCTION";
}
