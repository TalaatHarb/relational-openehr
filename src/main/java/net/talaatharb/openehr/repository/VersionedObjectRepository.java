package net.talaatharb.openehr.repository;

import net.talaatharb.openehr.entity.VersionedObjectEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VersionedObjectRepository extends JpaRepository<VersionedObjectEntity, String> {
}
