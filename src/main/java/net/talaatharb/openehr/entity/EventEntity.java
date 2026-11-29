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
@Table(name = "oe_event")
public class EventEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Column(name = "history_id", length = 36, nullable = false)
    private String historyId;

    @Column(name = "event_type", length = 32, nullable = false)
    private String eventType;

    @Column(name = "time_value", length = 64, nullable = false)
    private String timeValue;

    @Column(name = "width_value", length = 128)
    private String widthValue;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "math_function")
    private String mathFunction;

    @Column(name = "sample_count")
    private Integer sampleCount;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "event_time_utc", insertable = false, updatable = false)
    private LocalDateTime eventTimeUtc;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "event_time_status", length = 24, insertable = false, updatable = false)
    private String eventTimeStatus;
}
