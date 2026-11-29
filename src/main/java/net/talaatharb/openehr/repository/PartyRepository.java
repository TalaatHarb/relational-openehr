package net.talaatharb.openehr.repository;

import net.talaatharb.openehr.entity.PartyEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PartyRepository extends JpaRepository<PartyEntity, String> {
}
