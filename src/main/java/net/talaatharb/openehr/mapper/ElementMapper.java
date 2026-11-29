package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.ElementDto;
import net.talaatharb.openehr.entity.ElementEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface ElementMapper extends EntityDtoMapper<ElementEntity, ElementDto> {
}
