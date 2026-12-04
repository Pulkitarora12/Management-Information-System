package com.notes.notes.dto.masters;

import com.notes.notes.entity.masters.DataType;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class MasterFieldCreateDTO {
    private String fieldName;
    private DataType dataType;
    private List<FieldDataCreateDTO> fieldData;
}