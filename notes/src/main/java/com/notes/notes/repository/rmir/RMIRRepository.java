package com.notes.notes.repository.rmir;

import com.notes.notes.entity.rmir.RMIR;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface RMIRRepository extends JpaRepository<RMIR,Long> {
}
