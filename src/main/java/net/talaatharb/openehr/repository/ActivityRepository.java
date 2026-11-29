package net.talaatharb.openehr.repository;

import net.talaatharb.openehr.entity.ActivityEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ActivityRepository extends JpaRepository<ActivityEntity, String> {
}
