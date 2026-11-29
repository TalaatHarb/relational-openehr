package net.talaatharb.openehr.repository;

import net.talaatharb.openehr.entity.FolderEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FolderRepository extends JpaRepository<FolderEntity, String> {
}
