package net.talaatharb.openehr.repository;

import net.talaatharb.openehr.entity.LinkEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LinkRepository extends JpaRepository<LinkEntity, String> {
}
