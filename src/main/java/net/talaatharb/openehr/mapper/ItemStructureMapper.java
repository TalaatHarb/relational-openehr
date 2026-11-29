package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.ItemStructureDto;
import net.talaatharb.openehr.entity.ItemStructureEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface ItemStructureMapper extends EntityDtoMapper<ItemStructureEntity, ItemStructureDto> {
}
