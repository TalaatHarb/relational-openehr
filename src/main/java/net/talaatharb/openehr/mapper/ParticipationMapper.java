package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.ParticipationDto;
import net.talaatharb.openehr.entity.ParticipationEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface ParticipationMapper extends EntityDtoMapper<ParticipationEntity, ParticipationDto> {
}
