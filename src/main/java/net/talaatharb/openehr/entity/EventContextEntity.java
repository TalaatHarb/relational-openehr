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
@Table(name = "oe_event_context")
public class EventContextEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Column(name = "composition_id", length = 36, nullable = false)
    private String compositionId;

    @Column(name = "start_time", length = 64, nullable = false)
    private String startTime;

    @Column(name = "end_time", length = 64)
    private String endTime;

    @Column(name = "location", length = 255)
    private String location;

    @Column(name = "setting_code", length = 64, nullable = false)
    private String settingCode;

    @Column(name = "setting_value", length = 255, nullable = false)
    private String settingValue;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "health_care_facility")
    private String healthCareFacility;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "other_context")
    private String otherContext;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "start_time_utc", insertable = false, updatable = false)
    private LocalDateTime startTimeUtc;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "start_time_status", length = 24, insertable = false, updatable = false)
    private String startTimeStatus;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "end_time_utc", insertable = false, updatable = false)
    private LocalDateTime endTimeUtc;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "end_time_status", length = 24, insertable = false, updatable = false)
    private String endTimeStatus;
}
