package net.talaatharb.openehr.repository;

import net.talaatharb.openehr.entity.ParticipationEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ParticipationRepository extends JpaRepository<ParticipationEntity, String> {
}
