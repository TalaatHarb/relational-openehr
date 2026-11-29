package net.talaatharb.openehr.repository;

import net.talaatharb.openehr.entity.ArchetypeEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ArchetypeRepository extends JpaRepository<ArchetypeEntity, String> {
}
