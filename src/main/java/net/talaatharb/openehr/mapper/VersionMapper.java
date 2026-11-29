package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.VersionDto;
import net.talaatharb.openehr.entity.VersionEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface VersionMapper extends EntityDtoMapper<VersionEntity, VersionDto> {
}
