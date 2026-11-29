package net.talaatharb.openehr.repository;

import net.talaatharb.openehr.entity.ContactEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ContactRepository extends JpaRepository<ContactEntity, String> {
}
