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
@Table(name = "oe_locatable")
public class LocatableEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Column(name = "parent_id", length = 36)
    private String parentId;

    @Column(name = "ehr_id", length = 36)
    private String ehrId;

    @Column(name = "rm_type", length = 64, nullable = false)
    private String rmType;

    @Column(name = "archetype_node_id", length = 255, nullable = false)
    private String archetypeNodeId;

    @Column(name = "name_value", length = 1024, nullable = false)
    private String nameValue;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "name_payload")
    private String namePayload;

    @Column(name = "uid_value", length = 255)
    private String uidValue;

    @Column(name = "archetype_id", length = 255)
    private String archetypeId;

    @Column(name = "template_key", length = 36)
    private String templateKey;

    @Column(name = "rm_version", length = 32)
    private String rmVersion;

    @Column(name = "attribute_name", length = 64)
    private String attributeName;

    @Column(name = "ordinal", nullable = false)
    private Integer ordinal = 0;

    @Column(name = "archetype_path", length = 2048)
    private String archetypePath;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "feeder_audit")
    private String feederAudit;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "rm_payload")
    private String rmPayload;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "root_id", length = 36, insertable = false, updatable = false)
    private String rootId;
}
