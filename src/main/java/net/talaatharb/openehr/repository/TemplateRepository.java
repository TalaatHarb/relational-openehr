package net.talaatharb.openehr.repository;

import net.talaatharb.openehr.entity.TemplateEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TemplateRepository extends JpaRepository<TemplateEntity, String> {
}
