package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.ExtractDto;
import net.talaatharb.openehr.entity.ExtractEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface ExtractMapper extends EntityDtoMapper<ExtractEntity, ExtractDto> {
}
