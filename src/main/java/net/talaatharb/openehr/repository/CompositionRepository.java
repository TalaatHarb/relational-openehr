package net.talaatharb.openehr.repository;

import java.time.LocalDateTime;
import java.util.List;

import net.talaatharb.openehr.entity.CompositionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CompositionRepository extends JpaRepository<CompositionEntity, String> {

    @Query("""
            SELECT c FROM CompositionEntity c
            JOIN EventContextEntity x ON x.compositionId=c.id
            JOIN VersionEntity v ON v.dataId=c.id
            WHERE c.ehrId=:ehrId AND x.startTimeUtc<=:cutoff AND v.lifecycleStateCode='532'
              AND NOT EXISTS (
                  SELECT successor.id FROM VersionEntity successor
                  WHERE successor.versionedObjectId=v.versionedObjectId AND successor.revision>v.revision
              )
            ORDER BY x.startTimeUtc,c.id
            """)
    List<CompositionEntity> findCurrentByEhrIdAndStartedOnOrBefore(
            @Param("ehrId") String ehrId, @Param("cutoff") LocalDateTime cutoff);
}
