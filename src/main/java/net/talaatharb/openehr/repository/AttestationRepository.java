package net.talaatharb.openehr.repository;

import net.talaatharb.openehr.entity.AttestationEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AttestationRepository extends JpaRepository<AttestationEntity, String> {
}
