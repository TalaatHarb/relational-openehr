package net.talaatharb.openehr.repository;

import net.talaatharb.openehr.entity.PartyIdentityEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PartyIdentityRepository extends JpaRepository<PartyIdentityEntity, String> {
}
