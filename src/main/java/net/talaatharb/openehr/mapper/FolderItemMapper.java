package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.FolderItemDto;
import net.talaatharb.openehr.entity.FolderItemEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface FolderItemMapper extends EntityDtoMapper<FolderItemEntity, FolderItemDto> {
}
