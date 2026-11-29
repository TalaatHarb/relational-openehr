package net.talaatharb.openehr.repository;

import net.talaatharb.openehr.entity.AddressEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AddressRepository extends JpaRepository<AddressEntity, String> {
}
