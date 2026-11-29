package net.talaatharb.openehr.repository;

import net.talaatharb.openehr.entity.ExtractEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExtractRepository extends JpaRepository<ExtractEntity, String> {
}
