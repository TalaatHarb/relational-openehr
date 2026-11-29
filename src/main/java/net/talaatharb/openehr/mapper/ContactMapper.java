package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.ContactDto;
import net.talaatharb.openehr.entity.ContactEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface ContactMapper extends EntityDtoMapper<ContactEntity, ContactDto> {
}
