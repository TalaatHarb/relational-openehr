package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.LocatableDto;
import net.talaatharb.openehr.entity.LocatableEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface LocatableMapper extends EntityDtoMapper<LocatableEntity, LocatableDto> {
}
