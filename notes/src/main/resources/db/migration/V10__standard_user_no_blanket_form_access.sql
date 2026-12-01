-- FORM_BUILDER grants now apply to every custom form, so STANDARD_USER must not hold
-- FORM_BUILDER VIEW/CREATE any more: that would open every form to every user.
-- Access to a form is given through roles that hold that form's own FORM_<id> permissions.
DELETE rp FROM role_permission rp
JOIN app_role ro ON ro.id = rp.role_id AND ro.role_key = 'STANDARD_USER'
JOIN app_permission p ON p.id = rp.permission_id
JOIN app_resource r ON r.id = p.resource_id AND r.res_key = 'FORM_BUILDER'
JOIN app_action a ON a.id = p.action_id AND a.action_key IN ('VIEW', 'CREATE');
