package net.talaatharb.openehr.repository;

import java.util.Optional;

import jakarta.persistence.LockModeType;
import net.talaatharb.openehr.entity.VersionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface VersionRepository extends JpaRepository<VersionEntity, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<VersionEntity> findTopByVersionedObjectIdOrderByRevisionDesc(String versionedObjectId);

    Optional<VersionEntity> findByDataId(String dataId);

    Optional<VersionEntity> findFirstByVersionedObjectIdOrderByRevisionDesc(String versionedObjectId);
}
