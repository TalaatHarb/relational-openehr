package net.talaatharb.openehr.mapper;

import net.talaatharb.openehr.dto.ExtractChapterDto;
import net.talaatharb.openehr.entity.ExtractChapterEntity;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfiguration.class)
public interface ExtractChapterMapper extends EntityDtoMapper<ExtractChapterEntity, ExtractChapterDto> {
}
