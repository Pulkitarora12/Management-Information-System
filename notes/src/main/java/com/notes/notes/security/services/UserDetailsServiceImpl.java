package com.notes.notes.security.services;

import com.notes.notes.entity.auth.User;
import com.notes.notes.entity.permissions.RbacRole;
import com.notes.notes.repository.auth.UserRepository;
import com.notes.notes.service.permissions.AuthorizationService;
import com.notes.notes.service.permissions.UserRoleAssignmentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;


@Service
public class UserDetailsServiceImpl implements UserDetailsService {
    @Autowired
    UserRepository userRepository;

    @Autowired
    UserRoleAssignmentService userRoleAssignmentService;

    @Autowired
    AuthorizationService authorizationService;

    @Override
    @Transactional
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        User user = userRepository.findByUserName(username)
                .orElseThrow(() -> new UsernameNotFoundException("User Not Found with username: " + username));

        List<String> dynamicRoleKeys = userRoleAssignmentService.getRolesForUser(user.getUserId())
                .stream().map(RbacRole::getRoleKey).toList();
        var resourceActionGrants = authorizationService.grantedAuthoritiesFor(user.getUserId());

        return UserDetailsImpl.build(user, dynamicRoleKeys, resourceActionGrants);
    }

}
