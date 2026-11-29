package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.ActionInstructionDto;
import net.talaatharb.openehr.entity.ActionInstructionEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface ActionInstructionMapper extends EntityDtoMapper<ActionInstructionEntity, ActionInstructionDto> {
}
