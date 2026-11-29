package net.talaatharb.openehr.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "oe_action_instruction")
public class ActionInstructionEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Column(name = "instruction_id", length = 36, nullable = false)
    private String instructionId;

    @Column(name = "activity_id", length = 36, nullable = false)
    private String activityId;

    @Column(name = "ehr_id", length = 36, nullable = false)
    private String ehrId;

    @Column(name = "state_code", length = 64, nullable = false)
    private String stateCode;

    @Generated(event = EventType.INSERT)
    @Column(name = "action_type", length = 32, nullable = false, insertable = false, updatable = false)
    private String actionType = "ACTION";

    @Generated(event = EventType.INSERT)
    @Column(name = "instruction_type", length = 32, nullable = false, insertable = false, updatable = false)
    private String instructionType = "INSTRUCTION";
}
