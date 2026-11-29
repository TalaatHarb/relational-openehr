package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.DataValueDto;
import net.talaatharb.openehr.entity.DataValueEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface DataValueMapper extends EntityDtoMapper<DataValueEntity, DataValueDto> {
}
