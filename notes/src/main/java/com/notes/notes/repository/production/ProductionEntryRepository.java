package com.notes.notes.repository.production;

import com.notes.notes.entity.production.ProductionEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ProductionEntryRepository extends JpaRepository<ProductionEntry,Long> {

}
