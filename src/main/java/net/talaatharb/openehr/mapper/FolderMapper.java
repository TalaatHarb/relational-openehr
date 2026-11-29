package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.FolderDto;
import net.talaatharb.openehr.entity.FolderEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface FolderMapper extends EntityDtoMapper<FolderEntity, FolderDto> {
}
