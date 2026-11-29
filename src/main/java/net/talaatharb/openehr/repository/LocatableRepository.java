package net.talaatharb.openehr.repository;

import net.talaatharb.openehr.entity.LocatableEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LocatableRepository extends JpaRepository<LocatableEntity, String> {
}
