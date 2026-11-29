package net.talaatharb.openehr.repository;

import net.talaatharb.openehr.entity.FolderItemEntity;
import net.talaatharb.openehr.entity.FolderItemId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FolderItemRepository extends JpaRepository<FolderItemEntity, FolderItemId> {
}
