package com.notes.notes.repository.permissions;

import com.notes.notes.entity.permissions.RbacRole;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RbacRoleRepository extends JpaRepository<RbacRole, Long> {
    Optional<RbacRole> findByRoleKey(String roleKey);
    boolean existsByRoleKey(String roleKey);
}
