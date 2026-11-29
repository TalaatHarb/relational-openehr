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
@Table(name = "oe_template")
public class TemplateEntity {

    @Id
    @Column(name = "template_key", length = 36, nullable = false)
    private String templateKey;

    @Column(name = "template_id", length = 255, nullable = false)
    private String templateId;

    @Column(name = "template_version", length = 64, nullable = false)
    private String templateVersion;

    @Column(name = "root_archetype_id", length = 255, nullable = false)
    private String rootArchetypeId;

    @Column(name = "format", length = 32, nullable = false)
    private String format;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "definition", nullable = false)
    private String definition;
}
