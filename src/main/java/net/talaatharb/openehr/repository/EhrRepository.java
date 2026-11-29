package net.talaatharb.openehr.repository;

import java.util.Optional;

import net.talaatharb.openehr.entity.EhrEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EhrRepository extends JpaRepository<EhrEntity, String> {

    Optional<EhrEntity> findByUidValue(String uidValue);
}
