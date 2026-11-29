package net.talaatharb.openehr.repository;

import java.util.Optional;

import net.talaatharb.openehr.entity.EhrStatusEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EhrStatusRepository extends JpaRepository<EhrStatusEntity, String> {
    Optional<EhrStatusEntity> findByEhrId(String ehrId);
}
