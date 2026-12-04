package com.notes.notes.repository.permissions;

import com.notes.notes.entity.permissions.RbacResource;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RbacResourceRepository extends JpaRepository<RbacResource, Long> {
    Optional<RbacResource> findByResKey(String resKey);
    boolean existsByResKey(String resKey);
}
