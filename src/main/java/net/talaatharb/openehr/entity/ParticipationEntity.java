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
@Table(name = "oe_participation")
public class ParticipationEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Column(name = "entry_id", length = 36)
    private String entryId;

    @Column(name = "context_id", length = 36)
    private String contextId;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "performer", nullable = false)
    private String performer;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "function_value", nullable = false)
    private String functionValue;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "mode_value")
    private String modeValue;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "time_interval")
    private String timeInterval;

    @Column(name = "ordinal", nullable = false)
    private Integer ordinal = 0;
}
