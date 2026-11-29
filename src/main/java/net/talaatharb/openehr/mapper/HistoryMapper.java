package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.HistoryDto;
import net.talaatharb.openehr.entity.HistoryEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface HistoryMapper extends EntityDtoMapper<HistoryEntity, HistoryDto> {
}
