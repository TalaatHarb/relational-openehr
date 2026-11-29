package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.ActivityDto;
import net.talaatharb.openehr.entity.ActivityEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface ActivityMapper extends EntityDtoMapper<ActivityEntity, ActivityDto> {
}
