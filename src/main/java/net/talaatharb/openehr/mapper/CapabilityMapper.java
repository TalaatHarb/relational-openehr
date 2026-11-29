package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.CapabilityDto;
import net.talaatharb.openehr.entity.CapabilityEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface CapabilityMapper extends EntityDtoMapper<CapabilityEntity, CapabilityDto> {
}
