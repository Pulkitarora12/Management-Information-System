package com.notes.notes.service.forms.seed;

import com.notes.notes.entity.auth.User;
import com.notes.notes.entity.forms.FieldType;
import com.notes.notes.entity.forms.FormDefinition;
import com.notes.notes.entity.forms.FormField;
import com.notes.notes.entity.forms.FormLayout;
import com.notes.notes.entity.forms.StorageType;
import com.notes.notes.entity.permissions.PermissionScope;
import com.notes.notes.entity.permissions.RbacRole;
import com.notes.notes.entity.permissions.UserRole;
import com.notes.notes.repository.auth.UserRepository;
import com.notes.notes.repository.forms.FormDefinitionRepository;
import com.notes.notes.repository.masters.MasterRepository;
import com.notes.notes.repository.permissions.RbacActionRepository;
import com.notes.notes.repository.permissions.RbacPermissionRepository;
import com.notes.notes.repository.permissions.RbacResourceRepository;
import com.notes.notes.repository.permissions.UserRoleRepository;
import com.notes.notes.service.forms.FormDefinitionService;
import com.notes.notes.service.forms.MasterRefService;
import com.notes.notes.service.permissions.RoleService;
import com.notes.notes.service.permissions.UserRoleAssignmentService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * One-time set-up of the two college demo forms (lab equipment issue register, faculty leave
 * request), their masters, a role per form and the user assignments. Runs only when
 * {@code mis.seed.college-forms=true}; safe to run again, it skips whatever already exists.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "mis.seed.college-forms", havingValue = "true")
public class CollegeDemoSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(CollegeDemoSeeder.class);
    private static final String LAB_KEY = "lab_equipment_issue";
    private static final String LEAVE_KEY = "faculty_leave_request";

    private final MasterRefService masterRefService;
    private final MasterRepository masterRepository;
    private final FormDefinitionService formDefinitionService;
    private final FormDefinitionRepository formDefinitionRepository;
    private final RoleService roleService;
    private final UserRoleAssignmentService userRoleAssignmentService;
    private final UserRoleRepository userRoleRepository;
    private final UserRepository userRepository;
    private final RbacResourceRepository resourceRepository;
    private final RbacActionRepository actionRepository;
    private final RbacPermissionRepository permissionRepository;
    private final JdbcTemplate jdbc;

    @Value("${mis.seed.delete-old-forms:false}")
    private boolean deleteOldForms;
    @Value("${mis.seed.lab-user:}")
    private String labUser;
    @Value("${mis.seed.leave-user:}")
    private String leaveUser;

    @Override
    public void run(String... args) {
        if (deleteOldForms) {
            deleteOtherForms();
        }
        master("Lab Equipment", List.of("Lab", "Equipment"), List.of(
                List.of("Computer Lab", "Desktop PC"), List.of("Computer Lab", "Projector"),
                List.of("Electronics Lab", "Oscilloscope"), List.of("Electronics Lab", "Function Generator"),
                List.of("Physics Lab", "Spectrometer"), List.of("Physics Lab", "Vernier Caliper"),
                List.of("Chemistry Lab", "Microscope"), List.of("Chemistry Lab", "Burette Stand")));
        master("Faculty", List.of("Faculty Name", "Department"), List.of(
                List.of("Dr. Achal Kaushik", "CSE"), List.of("Prof. Neha Verma", "CSE"),
                List.of("Dr. Rajesh Gupta", "ECE"), List.of("Prof. Sunita Rao", "IT"),
                List.of("Dr. Amit Sharma", "ME"), List.of("Prof. Kavita Singh", "Physics")));
        master("Leave Reasons", List.of("Reason"), List.of(
                List.of("Medical"), List.of("Casual Leave"), List.of("Conference / Workshop"),
                List.of("Family Function"), List.of("Official Duty"), List.of("Others")));

        FormDefinition lab = form(LAB_KEY, "Lab Equipment Issue Register",
                "Report a problem with lab equipment. Who submitted it and when are recorded automatically.",
                FormLayout.TWO_COLUMN, List.of(
                        masterField("lab", "Lab", true, "Lab Equipment", "Lab"),
                        masterField("equipment", "Equipment", true, "Lab Equipment", "Equipment"),
                        field("issue", "Issue", FieldType.TEXT, true),
                        field("quantity", "Number of Equipments", FieldType.NUMBER, true)));
        FormDefinition leave = form(LEAVE_KEY, "Faculty Leave Request",
                "Apply for leave. Choose Others as the reason to describe it in your own words.",
                FormLayout.VERTICAL, List.of(
                        masterField("faculty", "Faculty", true, "Faculty", "Faculty Name"),
                        masterField("reason", "Leave Reason", true, "Leave Reasons", "Reason"),
                        field("from_date", "From Date", FieldType.DATE, true),
                        field("to_date", "To Date", FieldType.DATE, true),
                        field("days", "Number of Days", FieldType.NUMBER, true),
                        field("half_day", "Half Day", FieldType.BOOLEAN, false)));

        RbacRole labRole = role("LAB_REGISTER_OPERATOR", "Lab Register Operator",
                "Can view, add, edit and export the Lab Equipment Issue Register only.", lab,
                List.of("VIEW", "CREATE", "EDIT", "EXPORT"));
        RbacRole leaveRole = role("LEAVE_REQUEST_MANAGER", "Leave Request Manager",
                "Can view, add, edit, delete and export the Faculty Leave Request form only.", leave,
                List.of("VIEW", "CREATE", "EDIT", "DELETE", "EXPORT"));
        assign(labUser, labRole);
        assign(leaveUser, leaveRole);
        log.info("College demo forms ready: {} and {}", lab.getName(), leave.getName());
    }

    // ------------------------------------------------------------------ masters and forms

    private void master(String name, List<String> columns, List<List<String>> rows) {
        if (masterRepository.findAllByName(name).isEmpty()) {
            masterRefService.createMaster(new MasterRefService.ParsedMaster(name, columns, rows));
            log.info("Created master {}", name);
        }
    }

    private FormField masterField(String key, String label, boolean required, String masterName, String column) {
        FormField f = field(key, label, FieldType.MASTER_REF, required);
        f.setConfig("{\"source\":\"MASTER\",\"masterName\":\"" + masterName + "\",\"columnName\":\"" + column + "\"}");
        return f;
    }

    private FormField field(String key, String label, FieldType type, boolean required) {
        FormField f = new FormField();
        f.setFieldKey(key);
        f.setLabel(label);
        f.setType(type);
        f.setRequired(required);
        return f;
    }

    private FormDefinition form(String key, String name, String description, FormLayout layout, List<FormField> fields) {
        Optional<FormDefinition> existing = formDefinitionRepository.findByFormKey(key);
        if (existing.isPresent()) {
            return existing.get();
        }
        for (int i = 0; i < fields.size(); i++) {
            fields.get(i).setSortOrder(i);
            if (fields.get(i).getType() == FieldType.MASTER_REF) {
                fields.get(i).setConfig(masterRefService.validateConfig(fields.get(i), null));
            }
        }
        log.info("Creating form {}", name);
        return formDefinitionService.createForm(key, name, description, StorageType.RELATIONAL, fields, layout);
    }

    // ------------------------------------------------------------------ roles and users

    private RbacRole role(String key, String name, String description, FormDefinition form, List<String> actions) {
        RbacRole role = roleService.findByKey(key).orElseGet(() -> roleService.createRole(key, name, description));
        var resource = resourceRepository.findByResKey(form.resourceKey()).orElseThrow();
        Map<Long, PermissionScope> grants = new HashMap<>();
        for (String action : actions) {
            var act = actionRepository.findByActionKey(action).orElseThrow();
            var permission = permissionRepository.findByResourceIdAndActionId(resource.getId(), act.getId()).orElseThrow();
            grants.put(permission.getId(), PermissionScope.ALL);
        }
        roleService.savePermissionGrid(role.getId(), grants);
        return role;
    }

    private void assign(String username, RbacRole role) {
        if (username == null || username.isBlank()) {
            return;
        }
        User user = userRepository.findByUserName(username).orElse(null);
        if (user == null) {
            log.warn("User {} not found; role {} not assigned", username, role.getRoleKey());
            return;
        }
        Set<Long> roleIds = new HashSet<>();
        for (UserRole ur : userRoleRepository.findByUser_UserId(user.getUserId())) {
            roleIds.add(ur.getRole().getId());
        }
        roleIds.add(role.getId());
        userRoleAssignmentService.setRolesForUser(user.getUserId(), roleIds);
        log.info("Gave {} the role {}", username, role.getName());
    }

    // ------------------------------------------------------------------ removing the old test forms

    private void deleteOtherForms() {
        List<Long> ids = jdbc.queryForList(
                "SELECT id FROM form_definition WHERE form_key NOT IN (?, ?)", Long.class, LAB_KEY, LEAVE_KEY);
        for (Long id : ids) {
            List<Long> resourceIds = jdbc.queryForList(
                    "SELECT resource_id FROM form_definition WHERE id = ? AND resource_id IS NOT NULL", Long.class, id);
            jdbc.execute("DROP TABLE IF EXISTS form_data_" + id);
            jdbc.update("DELETE FROM form_value WHERE submission_id IN (SELECT id FROM form_submission WHERE form_id = ?)", id);
            jdbc.update("DELETE FROM form_submission_json WHERE submission_id IN (SELECT id FROM form_submission WHERE form_id = ?)", id);
            jdbc.update("DELETE FROM form_submission WHERE form_id = ?", id);
            jdbc.update("DELETE FROM form_field WHERE form_id = ?", id);
            jdbc.update("DELETE FROM form_definition WHERE id = ?", id);
            for (Long resourceId : resourceIds) {
                jdbc.update("DELETE FROM role_permission WHERE permission_id IN (SELECT id FROM app_permission WHERE resource_id = ?)", resourceId);
                jdbc.update("DELETE FROM app_permission WHERE resource_id = ?", resourceId);
                jdbc.update("DELETE FROM app_resource WHERE id = ?", resourceId);
            }
            log.info("Deleted old form {}", id);
        }
    }
}
