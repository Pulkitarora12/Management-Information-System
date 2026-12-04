package com.notes.notes.repository.production;

import com.notes.notes.entity.production.DowntimeEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface DownTimeRepository extends JpaRepository<DowntimeEntry, Long> {
}
