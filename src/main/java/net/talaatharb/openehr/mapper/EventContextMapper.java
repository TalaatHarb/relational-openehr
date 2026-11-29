package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.EventContextDto;
import net.talaatharb.openehr.entity.EventContextEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface EventContextMapper extends EntityDtoMapper<EventContextEntity, EventContextDto> {
}
