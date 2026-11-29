package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.ExtractContentDto;
import net.talaatharb.openehr.entity.ExtractContentEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface ExtractContentMapper extends EntityDtoMapper<ExtractContentEntity, ExtractContentDto> {
}
