package net.talaatharb.openehr.repository;

import net.talaatharb.openehr.entity.ContributionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ContributionRepository extends JpaRepository<ContributionEntity, String> {
}
