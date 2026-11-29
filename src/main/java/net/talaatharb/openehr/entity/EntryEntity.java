package net.talaatharb.openehr.entity;

import java.time.LocalDateTime;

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
@Table(name = "oe_entry")
public class EntryEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Column(name = "composition_id", length = 36, nullable = false)
    private String compositionId;

    @Column(name = "entry_type", length = 32, nullable = false)
    private String entryType;

    @Column(name = "language", length = 32)
    private String language;

    @Column(name = "encoding", length = 32)
    private String encoding;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "subject")
    private String subject;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "provider")
    private String provider;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "workflow_id")
    private String workflowId;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "guideline_id")
    private String guidelineId;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "narrative")
    private String narrative;

    @Column(name = "expiry_time", length = 64)
    private String expiryTime;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "workflow_definition")
    private String workflowDefinition;

    @Column(name = "action_time", length = 64)
    private String actionTime;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "ism_transition")
    private String ismTransition;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "instruction_details")
    private String instructionDetails;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "action_time_utc", insertable = false, updatable = false)
    private LocalDateTime actionTimeUtc;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "action_time_status", length = 24, insertable = false, updatable = false)
    private String actionTimeStatus;
}
