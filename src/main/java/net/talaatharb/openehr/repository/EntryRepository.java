package net.talaatharb.openehr.repository;

import java.util.Collection;
import java.util.List;

import net.talaatharb.openehr.entity.EntryEntity;
import net.talaatharb.openehr.repository.projection.AssessmentResult;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EntryRepository extends JpaRepository<EntryEntity, String> {

    long countByCompositionIdAndEntryType(String compositionId, String entryType);

    @Query("""
            SELECT new net.talaatharb.openehr.repository.projection.AssessmentResult(
                x.startTimeUtc,d.codeString,d.textValue,note.textValue,d.canonicalPayload)
            FROM CompositionEntity c
            JOIN EventContextEntity x ON x.compositionId=c.id
            JOIN EntryEntity e ON e.compositionId=c.id AND e.entryType='EVALUATION'
            JOIN LocatableEntity evaluation ON evaluation.id=e.id
            JOIN LocatableEntity tree ON tree.parentId=e.id AND tree.attributeName='data'
            JOIN LocatableEntity finding ON finding.parentId=tree.id AND finding.attributeName='items'
            JOIN ElementEntity diagnosis ON diagnosis.id=finding.id
            JOIN DataValueEntity d ON d.id=diagnosis.valueId AND d.rmType='DV_CODED_TEXT'
            JOIN LocatableEntity assessment ON assessment.parentId=tree.id AND assessment.attributeName='items'
            JOIN ElementEntity noteElement ON noteElement.id=assessment.id
            JOIN DataValueEntity note ON note.id=noteElement.valueId AND note.rmType='DV_TEXT'
            WHERE c.ehrId=:ehrId AND c.id IN :compositionIds AND evaluation.archetypeId=:archetypeId
              AND d.terminologyId=:terminologyId AND finding.archetypeNodeId=:diagnosisNodeId
              AND assessment.archetypeNodeId=:noteNodeId
            ORDER BY x.startTimeUtc,e.id
            """)
    List<AssessmentResult> findAssessmentsInCompositions(
            @Param("ehrId") String ehrId, @Param("compositionIds") Collection<String> compositionIds,
            @Param("archetypeId") String archetypeId, @Param("terminologyId") String terminologyId,
            @Param("diagnosisNodeId") String diagnosisNodeId, @Param("noteNodeId") String noteNodeId);
}
