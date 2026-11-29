package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.EhrStatusDto;
import net.talaatharb.openehr.entity.EhrStatusEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface EhrStatusMapper extends EntityDtoMapper<EhrStatusEntity, EhrStatusDto> {
}
