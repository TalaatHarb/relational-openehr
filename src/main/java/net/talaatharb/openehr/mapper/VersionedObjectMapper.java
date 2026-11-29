package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.VersionedObjectDto;
import net.talaatharb.openehr.entity.VersionedObjectEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface VersionedObjectMapper extends EntityDtoMapper<VersionedObjectEntity, VersionedObjectDto> {
}
