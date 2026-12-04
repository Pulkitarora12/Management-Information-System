package com.notes.notes.repository.masters;

import com.notes.notes.entity.masters.MasterField;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MasterFieldRepository extends JpaRepository<MasterField, Long> {

    // Fetch all fields for a specific master
    List<MasterField> findByMasterId(Long masterId);
}