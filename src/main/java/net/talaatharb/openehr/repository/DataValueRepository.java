package net.talaatharb.openehr.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import net.talaatharb.openehr.entity.DataValueEntity;
import net.talaatharb.openehr.repository.projection.MeasurementResult;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DataValueRepository extends JpaRepository<DataValueEntity, String> {

    @Query("""
            SELECT new net.talaatharb.openehr.repository.projection.MeasurementResult(
                ev.eventTimeUtc,dv.magnitude,dv.units,dv.canonicalPayload)
            FROM CompositionEntity c
            JOIN EntryEntity e ON e.compositionId=c.id AND e.entryType='OBSERVATION'
            JOIN LocatableEntity observation ON observation.id=e.id
            JOIN HistoryEntity h ON h.entryId=e.id
            JOIN LocatableEntity history ON history.id=h.id
                AND history.parentId=e.id AND history.attributeName='data'
            JOIN EventEntity ev ON ev.historyId=h.id AND ev.eventType='POINT_EVENT'
            JOIN LocatableEntity tree ON tree.parentId=ev.id AND tree.attributeName='data'
            JOIN LocatableEntity field ON field.parentId=tree.id AND field.attributeName='items'
            JOIN ElementEntity element ON element.id=field.id
            JOIN DataValueEntity dv ON dv.id=element.valueId AND dv.rmType='DV_QUANTITY'
            WHERE c.ehrId=:ehrId AND c.id IN :compositionIds
              AND observation.archetypeId=:archetypeId AND field.archetypeNodeId=:nodeId
              AND ev.eventTimeUtc<=:cutoff
            ORDER BY ev.eventTimeUtc,field.ordinal,field.id
            """)
    List<MeasurementResult> findMeasurementsInCompositions(
            @Param("ehrId") String ehrId, @Param("compositionIds") Collection<String> compositionIds,
            @Param("archetypeId") String archetypeId, @Param("nodeId") String nodeId,
            @Param("cutoff") LocalDateTime cutoff);
}
