package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.CompositionDto;
import net.talaatharb.openehr.entity.CompositionEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface CompositionMapper extends EntityDtoMapper<CompositionEntity, CompositionDto> {
}
