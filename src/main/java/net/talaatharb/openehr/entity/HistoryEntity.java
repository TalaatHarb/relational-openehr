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
@Table(name = "oe_history")
public class HistoryEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Column(name = "entry_id", length = 36, nullable = false)
    private String entryId;

    @Column(name = "origin", length = 64, nullable = false)
    private String origin;

    @Column(name = "period_value", length = 128)
    private String periodValue;

    @Column(name = "duration_value", length = 128)
    private String durationValue;

    @Generated(event = EventType.INSERT)
    @Column(name = "owner_entry_type", length = 32, nullable = false, insertable = false, updatable = false)
    private String ownerEntryType = "OBSERVATION";

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "origin_utc", insertable = false, updatable = false)
    private LocalDateTime originUtc;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "origin_time_status", length = 24, insertable = false, updatable = false)
    private String originTimeStatus;
}
