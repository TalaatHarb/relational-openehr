package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.PartyIdentityDto;
import net.talaatharb.openehr.entity.PartyIdentityEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface PartyIdentityMapper extends EntityDtoMapper<PartyIdentityEntity, PartyIdentityDto> {
}
