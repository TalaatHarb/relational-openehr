package net.talaatharb.openehr.repository;

import net.talaatharb.openehr.entity.ActionInstructionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ActionInstructionRepository extends JpaRepository<ActionInstructionEntity, String> {
}
