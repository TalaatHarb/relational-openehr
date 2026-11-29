package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.PartyRelationshipDto;
import net.talaatharb.openehr.entity.PartyRelationshipEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface PartyRelationshipMapper extends EntityDtoMapper<PartyRelationshipEntity, PartyRelationshipDto> {
}
