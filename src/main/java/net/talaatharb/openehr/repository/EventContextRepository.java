package net.talaatharb.openehr.repository;

import net.talaatharb.openehr.entity.EventContextEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EventContextRepository extends JpaRepository<EventContextEntity, String> {
}
