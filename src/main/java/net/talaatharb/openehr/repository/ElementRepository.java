package net.talaatharb.openehr.repository;

import net.talaatharb.openehr.entity.ElementEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ElementRepository extends JpaRepository<ElementEntity, String> {
}
