package net.talaatharb.openehr.repository;

import net.talaatharb.openehr.entity.EventEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EventRepository extends JpaRepository<EventEntity, String> {
}
