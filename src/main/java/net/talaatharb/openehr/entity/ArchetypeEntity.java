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
@Table(name = "oe_archetype")
public class ArchetypeEntity {

    @Id
    @Column(name = "archetype_id", length = 255, nullable = false)
    private String archetypeId;

    @Column(name = "rm_type", length = 64, nullable = false)
    private String rmType;

    @Column(name = "rm_version", length = 32, nullable = false)
    private String rmVersion;

    @Column(name = "adl_version", length = 32, nullable = false)
    private String adlVersion;

    @Column(name = "original_language", length = 32, nullable = false)
    private String originalLanguage;

    @Column(name = "concept", length = 255, nullable = false)
    private String concept;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "definition", nullable = false)
    private String definition;

    @Column(name = "source_uri", length = 2048)
    private String sourceUri;
}
