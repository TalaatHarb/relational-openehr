package net.talaatharb.openehr.repository;

import net.talaatharb.openehr.entity.HistoryEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HistoryRepository extends JpaRepository<HistoryEntity, String> {
}
