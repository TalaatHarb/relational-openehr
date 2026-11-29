package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.EventDto;
import net.talaatharb.openehr.entity.EventEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface EventMapper extends EntityDtoMapper<EventEntity, EventDto> {
}
