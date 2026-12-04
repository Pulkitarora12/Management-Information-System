package com.notes.notes.service.rmir;

import com.notes.notes.dto.rmir.RMIRRequestDTO;
import com.notes.notes.entity.rmir.RMIR;

import java.time.LocalDate;
import java.util.List;

public interface RMIRService {
    RMIR saveRMIR(RMIRRequestDTO dto);

    List<RMIR> getAllEntries();

    List<RMIR> getFilteredEntries(
            Integer month,
            LocalDate createdDate,
            String part,
            String supplier,
            String grade,
            String inspector,
            boolean overweight
    );

    public void deleteRMIR(Long id);

}