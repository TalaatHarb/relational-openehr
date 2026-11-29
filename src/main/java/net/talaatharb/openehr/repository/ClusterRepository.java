package net.talaatharb.openehr.repository;

import net.talaatharb.openehr.entity.ClusterEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClusterRepository extends JpaRepository<ClusterEntity, String> {
}
