package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.SectionDto;
import net.talaatharb.openehr.entity.SectionEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface SectionMapper extends EntityDtoMapper<SectionEntity, SectionDto> {
}
