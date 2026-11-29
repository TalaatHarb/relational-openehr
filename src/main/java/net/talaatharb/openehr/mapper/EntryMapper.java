package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.EntryDto;
import net.talaatharb.openehr.entity.EntryEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface EntryMapper extends EntityDtoMapper<EntryEntity, EntryDto> {
}
