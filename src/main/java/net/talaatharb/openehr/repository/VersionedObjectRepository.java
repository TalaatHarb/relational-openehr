package net.talaatharb.openehr.repository;

import java.util.Optional;

import jakarta.persistence.LockModeType;
import net.talaatharb.openehr.entity.VersionedObjectEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VersionedObjectRepository extends JpaRepository<VersionedObjectEntity, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM VersionedObjectEntity v WHERE v.id=:id AND v.ehrId=:ehrId")
    Optional<VersionedObjectEntity> findForUpdate(@Param("id") String id, @Param("ehrId") String ehrId);
}
