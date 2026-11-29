package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.TemplateDto;
import net.talaatharb.openehr.entity.TemplateEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface TemplateMapper extends EntityDtoMapper<TemplateEntity, TemplateDto> {
}
