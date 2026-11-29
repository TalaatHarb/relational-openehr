package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.PartyDto;
import net.talaatharb.openehr.entity.PartyEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface PartyMapper extends EntityDtoMapper<PartyEntity, PartyDto> {
}
