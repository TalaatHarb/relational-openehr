package net.talaatharb.openehr.repository;

import java.util.Optional;

import net.talaatharb.openehr.entity.VersionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VersionRepository extends JpaRepository<VersionEntity, String> {

    Optional<VersionEntity> findByDataId(String dataId);

    Optional<VersionEntity> findFirstByVersionedObjectIdOrderByRevisionDesc(String versionedObjectId);
}
