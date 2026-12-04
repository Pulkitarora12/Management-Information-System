package com.notes.notes.repository.permissions;

import com.notes.notes.entity.permissions.RolePermission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RolePermissionRepository extends JpaRepository<RolePermission, com.notes.notes.entity.permissions.RolePermissionId> {
    List<RolePermission> findByRole_Id(Long roleId);
    List<RolePermission> findByRole_IdIn(List<Long> roleIds);
    void deleteByRole_Id(Long roleId);
}
