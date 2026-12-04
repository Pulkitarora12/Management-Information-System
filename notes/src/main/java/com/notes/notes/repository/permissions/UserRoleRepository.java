package com.notes.notes.repository.permissions;

import com.notes.notes.entity.permissions.UserRole;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UserRoleRepository extends JpaRepository<UserRole, com.notes.notes.entity.permissions.UserRoleId> {
    List<UserRole> findByUser_UserId(Long userId);
    void deleteByUser_UserId(Long userId);
}
