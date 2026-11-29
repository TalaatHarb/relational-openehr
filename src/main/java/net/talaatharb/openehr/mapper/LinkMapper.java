package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.LinkDto;
import net.talaatharb.openehr.entity.LinkEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface LinkMapper extends EntityDtoMapper<LinkEntity, LinkDto> {
}
