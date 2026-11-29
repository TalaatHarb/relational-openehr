package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.ArchetypeDto;
import net.talaatharb.openehr.entity.ArchetypeEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface ArchetypeMapper extends EntityDtoMapper<ArchetypeEntity, ArchetypeDto> {
}
