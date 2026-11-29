package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.EhrDto;
import net.talaatharb.openehr.entity.EhrEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface EhrMapper extends EntityDtoMapper<EhrEntity, EhrDto> {
}
