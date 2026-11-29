package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.AddressDto;
import net.talaatharb.openehr.entity.AddressEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface AddressMapper extends EntityDtoMapper<AddressEntity, AddressDto> {
}
