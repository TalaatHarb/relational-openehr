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
@Table(name = "oe_version")
public class VersionEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Column(name = "versioned_object_id", length = 36, nullable = false)
    private String versionedObjectId;

    @Column(name = "version_uid", length = 255, nullable = false)
    private String versionUid;

    @Column(name = "version_type", length = 32, nullable = false)
    private String versionType;

    @Column(name = "preceding_version_uid", length = 255)
    private String precedingVersionUid;

    @Column(name = "contribution_id", length = 36, nullable = false)
    private String contributionId;

    @Column(name = "data_id", length = 36)
    private String dataId;

    @Column(name = "lifecycle_state_code", length = 64, nullable = false)
    private String lifecycleStateCode;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "commit_audit", nullable = false)
    private String commitAudit;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "canonical_payload", nullable = false)
    private String canonicalPayload;

    @Generated(event = EventType.INSERT)
    @Column(name = "revision", insertable = false, updatable = false)
    private Integer revision;
}
