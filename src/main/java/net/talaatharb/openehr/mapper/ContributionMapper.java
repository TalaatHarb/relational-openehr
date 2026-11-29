package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.ContributionDto;
import net.talaatharb.openehr.entity.ContributionEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface ContributionMapper extends EntityDtoMapper<ContributionEntity, ContributionDto> {
}
