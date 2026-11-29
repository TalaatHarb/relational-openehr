package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.AttestationDto;
import net.talaatharb.openehr.entity.AttestationEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface AttestationMapper extends EntityDtoMapper<AttestationEntity, AttestationDto> {
}
