package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.ClusterDto;
import net.talaatharb.openehr.entity.ClusterEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface ClusterMapper extends EntityDtoMapper<ClusterEntity, ClusterDto> {
}
