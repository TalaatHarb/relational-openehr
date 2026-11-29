package net.talaatharb.openehr.entity;

import java.math.BigDecimal;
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
@Table(name = "oe_data_value")
public class DataValueEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Column(name = "rm_type", length = 64, nullable = false)
    private String rmType;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "canonical_payload", nullable = false)
    private String canonicalPayload;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "text_value")
    private String textValue;

    @Column(name = "magnitude", precision = 38, scale = 12)
    private BigDecimal magnitude;

    @Column(name = "units", length = 255)
    private String units;

    @Column(name = "precision_value")
    private Integer precisionValue;

    @Column(name = "terminology_id", length = 255)
    private String terminologyId;

    @Column(name = "code_string", length = 255)
    private String codeString;

    @Column(name = "temporal_value", length = 128)
    private String temporalValue;

    @Column(name = "boolean_value")
    private Boolean booleanValue;

    @Column(name = "uri_value", length = 2048)
    private String uriValue;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "temporal_utc", insertable = false, updatable = false)
    private LocalDateTime temporalUtc;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "temporal_time_status", length = 24, insertable = false, updatable = false)
    private String temporalTimeStatus;
}
