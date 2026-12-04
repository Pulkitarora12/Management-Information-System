package com.notes.notes.repository.masters;

import com.notes.notes.entity.masters.Master;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MasterRepository extends JpaRepository<Master, Long> {

    Master findByName(String name);

    boolean existsByName(String name);

    java.util.List<Master> findAllByName(String name);
}
