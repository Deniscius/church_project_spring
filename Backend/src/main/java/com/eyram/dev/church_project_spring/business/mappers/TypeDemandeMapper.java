package com.eyram.dev.church_project_spring.business.mappers;

import com.eyram.dev.church_project_spring.business.DTO.request.TypeDemandeRequest;
import com.eyram.dev.church_project_spring.business.DTO.response.TypeDemandeResponse;
import com.eyram.dev.church_project_spring.business.entities.TypeDemande;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.NullValuePropertyMappingStrategy;

@Mapper(componentModel = "spring")
public interface TypeDemandeMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "publicId", ignore = true)
    @Mapping(target = "statusDel", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "paroisse", ignore = true)
    @Mapping(target = "joursCelebrationAutorises", ignore = true)
    TypeDemande dtoToModel(TypeDemandeRequest request);

    @Mapping(target = "paroissePublicId", source = "paroisse.publicId")
    @Mapping(target = "paroisseNom", source = "paroisse.nom")
    TypeDemandeResponse modelToDto(TypeDemande entity);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "publicId", ignore = true)
    @Mapping(target = "statusDel", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "paroisse", ignore = true)
    @Mapping(target = "joursCelebrationAutorises", ignore = true)
    void updateEntityFromDto(TypeDemandeRequest request, @MappingTarget TypeDemande entity);
}