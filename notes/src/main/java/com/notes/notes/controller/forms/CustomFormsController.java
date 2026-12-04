package com.notes.notes.controller.forms;

import com.notes.notes.entity.auth.User;
import com.notes.notes.entity.forms.FieldType;
import com.notes.notes.entity.forms.FormDefinition;
import com.notes.notes.entity.forms.FormField;
import com.notes.notes.entity.forms.FormLayout;
import com.notes.notes.entity.forms.FormSubmission;
import com.notes.notes.entity.forms.StorageType;
import com.notes.notes.entity.permissions.PermissionScope;
import com.notes.notes.repository.auth.UserRepository;
import com.notes.notes.repository.forms.FormSubmissionRepository;
import com.notes.notes.security.permissions.PermissionGuard;
import com.notes.notes.security.services.CurrentUserProvider;
import com.notes.notes.service.forms.FormDefinitionService;
import com.notes.notes.service.forms.MasterRefService;
import com.notes.notes.service.forms.storage.QuerySpec;
import com.notes.notes.service.forms.storage.SubmissionRecord;
import com.notes.notes.service.forms.storage.SubmissionStoreRouter;
import com.notes.notes.service.permissions.AuthorizationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.UUID;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Admin screens to design a custom form (RELATIONAL storage only - the strategy the
 * benchmark showed is fastest and smallest; EAV/JSON remain available in the storage
 * layer for comparison but are not offered here), plus per-form screens to view and
 * submit entries. Each form auto-registers its own FORM_&lt;id&gt; resource on creation
 * (FormDefinitionService) and is gated by it here, independent of the top-level
 * FORM_BUILDER gate that only controls whether the Create/List buttons are visible.
 */
@Slf4j
@Controller
@RequestMapping("/custom-forms")
@RequiredArgsConstructor
public class CustomFormsController {

    private static final String STAGED_MASTERS = "stagedFormMasters";

    private final FormDefinitionService formDefinitionService;
    private final MasterRefService masterRefService;
    private final SubmissionStoreRouter submissionStoreRouter;
    private final FormSubmissionRepository formSubmissionRepository;
    private final CurrentUserProvider currentUserProvider;
    private final UserRepository userRepository;
    private final AuthorizationService authorizationService;
    private final PermissionGuard permissionGuard;

    // anyone signed in may open the list; the page shows only the forms they hold rights on
    @PreAuthorize("isAuthenticated()")
    @GetMapping
    public String listForms(Model model) {
        model.addAttribute("forms", formDefinitionService.listActiveForms());
        return "forms/List";
    }

    /** Deleting a whole form (not just an entry) is a form-builder right, so it is checked on FORM_BUILDER. */
    @PreAuthorize("@authz.can('FORM_BUILDER','DELETE')")
    @PostMapping("/{id}/delete")
    public String deleteForm(@PathVariable Long id) {
        formDefinitionService.deleteForm(id);
        return "redirect:/custom-forms?deleted";
    }

    @PreAuthorize("@authz.can('FORM_BUILDER','CREATE')")
    @GetMapping("/new")
    public String newFormDesigner(Model model) {
        model.addAttribute("fieldTypes", fieldTypesForDesigner());
        model.addAttribute("layouts", FormLayout.values());
        model.addAttribute("currentLayout", FormLayout.VERTICAL.name());
        return "forms/Designer";
    }

    @PreAuthorize("@authz.can('FORM_BUILDER','CREATE')")
    @PostMapping("/new")
    public ResponseEntity<Map<String, Object>> createForm(@RequestParam String formKey, @RequestParam String name,
                                                           @RequestParam(required = false) String description,
                                                           @RequestParam(required = false) String layout,
                                                           HttpServletRequest request, HttpSession session) {
        try {
            List<FormField> fields = parseDesignerFields(request);
            Map<String, MasterRefService.ParsedMaster> uploads = takeUploads(fields, session);
            FormDefinition form = formDefinitionService.createFormWithMasters(
                    formKey.trim().toLowerCase().replace(' ', '_'), name, description,
                    StorageType.RELATIONAL, fields, uploads, FormLayout.parse(layout));
            return done("/custom-forms?created=" + form.getId());
        } catch (IllegalArgumentException e) {
            return failed(e.getMessage());
        } catch (RuntimeException e) {
            log.error("Could not create custom form {}", formKey, e);
            return failed("Could not create the form. Please try again.");
        }
    }

    /**
     * The designer screens submit in the background so a problem can be shown at the top of the
     * page without reloading it (which would wipe everything typed in). Both outcomes are JSON.
     */
    private ResponseEntity<Map<String, Object>> done(String redirectUrl) {
        return ResponseEntity.ok(Map.of("redirect", redirectUrl));
    }

    private ResponseEntity<Map<String, Object>> failed(String message) {
        return ResponseEntity.badRequest().body(Map.of("error", message));
    }

    /** Lists the generic masters (name + columns) for the designer's "pick a master" choice. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/masters-info")
    @ResponseBody
    public List<MasterRefService.MasterInfo> mastersInfo() {
        return masterRefService.listMasters();
    }

    /** The values of one master column, so the designer preview can show a working dropdown. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/master-values")
    @ResponseBody
    public List<String> masterValues(@RequestParam String name, @RequestParam String column) {
        return masterRefService.masterValues(name, column).getOptions();
    }

    /**
     * Reads an uploaded master file and holds it in the session. NOTHING is saved here: the master
     * is created only when the form itself is saved.
     */
    @PreAuthorize("@authz.can('MASTERS','CREATE')")
    @PostMapping("/master-preview")
    @ResponseBody
    @SuppressWarnings("unchecked")
    public ResponseEntity<Map<String, Object>> previewMaster(@RequestParam("file") MultipartFile file,
                                                              HttpSession session) {
        try {
            MasterRefService.ParsedMaster parsed = masterRefService.parse(file);
            masterRefService.requireNameFree(parsed.name());
            Map<String, MasterRefService.ParsedMaster> staged =
                    (Map<String, MasterRefService.ParsedMaster>) session.getAttribute(STAGED_MASTERS);
            if (staged == null) {
                staged = new HashMap<>();
                session.setAttribute(STAGED_MASTERS, staged);
            }
            String token = UUID.randomUUID().toString();
            staged.put(token, parsed);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("token", token);
            body.put("name", parsed.name());
            body.put("columns", parsed.columns());
            body.put("rowCount", parsed.rows().size());
            body.put("values", masterRefService.distinctValuesByColumn(parsed));
            return ResponseEntity.ok(body);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.warn("Could not read uploaded master", e);
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Could not read that file. Check the layout and try again."));
        }
    }

    /** Looks up the staged uploads for the fields being saved, by field key; unknown tokens are rejected. */
    @SuppressWarnings("unchecked")
    private Map<String, MasterRefService.ParsedMaster> takeUploads(List<FormField> fields, HttpSession session) {
        Map<String, MasterRefService.ParsedMaster> staged =
                (Map<String, MasterRefService.ParsedMaster>) session.getAttribute(STAGED_MASTERS);
        Map<String, MasterRefService.ParsedMaster> uploads = new HashMap<>();
        for (FormField field : fields) {
            String token = field.getUploadToken();
            if (token == null || token.isBlank()) {
                continue;
            }
            MasterRefService.ParsedMaster parsed = staged == null ? null : staged.get(token);
            if (parsed == null) {
                throw new IllegalArgumentException("The uploaded master for \"" + field.getLabel()
                        + "\" has expired. Upload it again.");
            }
            uploads.put(field.getFieldKey(), parsed);
        }
        return uploads;
    }

    /**
     * Edit a form's definition (name, description, field labels/required, add/remove fields).
     * Needs EDIT with scope ALL on this form or on FORM_BUILDER (which applies to every form):
     * the design is shared by everyone's entries, so a permission over OWN records is not enough.
     */
    @PreAuthorize("@authz.scope('FORM_' + #id, 'EDIT') == 'ALL'")
    @GetMapping("/{id}/edit")
    public String editFormScreen(@PathVariable Long id, Model model) {
        FormDefinition form = formDefinitionService.getForm(id);
        Map<Long, String> sources = new HashMap<>();        // master-based lists: read-only summary
        Map<Long, String> optionJson = new HashMap<>();     // typed-option lists: editable
        for (FormField field : form.getActiveFields()) {
            if (field.getType() == FieldType.MASTER_REF && field.getConfig() != null) {
                if (masterRefService.isOptionsSource(field)) {
                    optionJson.put(field.getId(), masterRefService.optionsAsJson(field));
                } else {
                    sources.put(field.getId(), masterRefService.describe(field));
                }
            }
        }
        model.addAttribute("form", form);
        model.addAttribute("sources", sources);
        model.addAttribute("optionJson", optionJson);
        model.addAttribute("layouts", FormLayout.values());
        model.addAttribute("currentLayout", form.getLayout().name());
        model.addAttribute("fieldTypes", fieldTypesForDesigner());
        return "forms/Edit";
    }

    @PreAuthorize("@authz.scope('FORM_' + #id, 'EDIT') == 'ALL'")
    @PostMapping("/{id}/edit")
    public ResponseEntity<Map<String, Object>> saveFormEdit(@PathVariable Long id, @RequestParam String name,
                                                             @RequestParam(required = false) String description,
                                                             @RequestParam(required = false) String layout,
                                                           HttpServletRequest request, HttpSession session) {
        try {
            List<FormField> newFields = parseDesignerFields(request);
            formDefinitionService.updateForm(id, name, description,
                    parseExistingFieldUpdates(request), newFields, takeUploads(newFields, session),
                    layout == null ? null : FormLayout.parse(layout));
            return done("/custom-forms/" + id + "/view?updated=1");
        } catch (IllegalArgumentException e) {
            return failed(e.getMessage());
        } catch (RuntimeException e) {
            log.error("Could not update custom form {}", id, e);
            return failed("Could not save the changes. Please try again.");
        }
    }

    /** Edit screen posts existing_id[]/existing_label[]/existing_required[]/existing_remove[] as parallel arrays. */
    private List<FormDefinitionService.ExistingFieldUpdate> parseExistingFieldUpdates(HttpServletRequest request) {
        String[] ids = request.getParameterValues("existing_id");
        String[] labels = request.getParameterValues("existing_label");
        String[] required = request.getParameterValues("existing_required");
        String[] remove = request.getParameterValues("existing_remove");
        String[] configs = request.getParameterValues("existing_config");
        List<FormDefinitionService.ExistingFieldUpdate> updates = new ArrayList<>();
        if (ids == null) {
            return updates;
        }
        for (int i = 0; i < ids.length; i++) {
            updates.add(new FormDefinitionService.ExistingFieldUpdate(
                    Long.valueOf(ids[i]), labels[i], "true".equals(required[i]), "true".equals(remove[i]),
                    configs != null && i < configs.length ? configs[i] : null));
        }
        return updates;
    }

    @PreAuthorize("@authz.can('FORM_' + #id, 'VIEW')")
    @GetMapping("/{id}/view")
    public String viewSubmissions(@PathVariable Long id, Model model) {
        FormDefinition form = formDefinitionService.getForm(id);
        QuerySpec spec = new QuerySpec().page(0, 100).sortBy(null, true).ownerId(ownerFilter(id, "VIEW"));
        List<SubmissionRecord> records = submissionStoreRouter.query(form, form.getActiveFields(), spec);
        model.addAttribute("form", form);
        model.addAttribute("records", records);
        model.addAttribute("meta", submissionMeta(id));
        return "forms/View";
    }

    /** Submission id to its header row (who and when), so the list can show the submitter and time. */
    private Map<Long, FormSubmission> submissionMeta(Long formId) {
        Map<Long, FormSubmission> meta = new HashMap<>();
        for (FormSubmission s : formSubmissionRepository.findByFormIdWithCreator(formId)) {
            meta.put(s.getId(), s);
        }
        return meta;
    }

    private static String submitterName(FormSubmission s) {
        if (s == null || s.getCreatedBy() == null) {
            return "";
        }
        String name = s.getCreatedBy().getEmployeeFullName();
        return name != null && !name.isBlank() ? name : s.getCreatedBy().getUserName();
    }

    /** Downloads every entry of the form as an Excel file, with the submitter and time first. */
    @PreAuthorize("@authz.can('FORM_' + #id, 'EXPORT')")
    @GetMapping("/{id}/export")
    public ResponseEntity<byte[]> exportSubmissions(@PathVariable Long id) throws java.io.IOException {
        FormDefinition form = formDefinitionService.getForm(id);
        List<FormField> fields = form.getActiveFields();
        QuerySpec spec = new QuerySpec().page(0, 100000).sortBy(null, false).ownerId(ownerFilter(id, "EXPORT"));
        List<SubmissionRecord> records = submissionStoreRouter.query(form, fields, spec);
        Map<Long, FormSubmission> meta = submissionMeta(id);
        java.time.format.DateTimeFormatter stamp = java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm");

        try (org.apache.poi.xssf.usermodel.XSSFWorkbook wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook();
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            org.apache.poi.ss.usermodel.Sheet sheet = wb.createSheet("Entries");
            org.apache.poi.ss.usermodel.CellStyle bold = wb.createCellStyle();
            org.apache.poi.ss.usermodel.Font font = wb.createFont();
            font.setBold(true);
            bold.setFont(font);

            List<String> headers = new ArrayList<>(List.of("Submitted by", "Submitted at"));
            fields.forEach(f -> headers.add(f.getLabel()));
            org.apache.poi.ss.usermodel.Row head = sheet.createRow(0);
            for (int c = 0; c < headers.size(); c++) {
                org.apache.poi.ss.usermodel.Cell cell = head.createCell(c);
                cell.setCellValue(headers.get(c));
                cell.setCellStyle(bold);
            }
            int rowNum = 1;
            for (SubmissionRecord r : records) {
                FormSubmission m = meta.get(r.submissionId());
                org.apache.poi.ss.usermodel.Row row = sheet.createRow(rowNum++);
                row.createCell(0).setCellValue(submitterName(m));
                row.createCell(1).setCellValue(m != null && m.getCreatedAt() != null ? m.getCreatedAt().format(stamp) : "");
                for (int c = 0; c < fields.size(); c++) {
                    Object v = r.values().get(fields.get(c).getFieldKey());
                    org.apache.poi.ss.usermodel.Cell cell = row.createCell(c + 2);
                    if (v instanceof Number n) {
                        cell.setCellValue(n.doubleValue());
                    } else if (v != null) {
                        cell.setCellValue(v.toString());
                    }
                }
            }
            for (int c = 0; c < headers.size(); c++) {
                sheet.autoSizeColumn(c);
            }
            wb.write(out);
            String file = form.getFormKey().replaceAll("[^A-Za-z0-9_-]", "_") + "_entries.xlsx";
            return ResponseEntity.ok()
                    .header("Content-Disposition", "attachment; filename=\"" + file + "\"")
                    .contentType(MediaType.parseMediaType(
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                    .body(out.toByteArray());
        }
    }

    @PreAuthorize("@authz.can('FORM_' + #id, 'CREATE')")
    @GetMapping("/{id}/entry")
    public String newEntryForm(@PathVariable Long id, Model model) {
        FormDefinition form = formDefinitionService.getForm(id);
        model.addAttribute("form", form);
        model.addAttribute("values", Map.of());
        model.addAttribute("submissionId", (Long) null);
        addListFieldAttributes(model, form);
        return "forms/Entry";
    }

    @PreAuthorize("@authz.can('FORM_' + #id, 'CREATE')")
    @PostMapping("/{id}/entry")
    public String saveEntry(@PathVariable Long id, HttpServletRequest request) {
        FormDefinition form = formDefinitionService.getForm(id);

        FormSubmission submission = new FormSubmission();
        submission.setForm(form);
        submission.setFormVersion(form.getVersion());
        Long userId = currentUserProvider.currentUserId();
        if (userId != null) {
            User user = userRepository.findById(userId).orElse(null);
            submission.setCreatedBy(user);
        }
        submission = formSubmissionRepository.save(submission);

        Map<String, Object> values = parseEntryValues(request, form.getActiveFields());
        submissionStoreRouter.save(form, form.getActiveFields(), submission.getId(), values);
        return "redirect:/custom-forms/" + id + "/view";
    }

    @PreAuthorize("@authz.can('FORM_' + #id, 'EDIT')")
    @GetMapping("/{id}/entry/{submissionId}")
    public String editEntryForm(@PathVariable Long id, @PathVariable Long submissionId, Model model) {
        FormDefinition form = formDefinitionService.getForm(id);
        requireEntryAccess(id, submissionId, "EDIT");
        Map<String, Object> values = submissionStoreRouter.findById(form, form.getActiveFields(), submissionId);
        model.addAttribute("form", form);
        model.addAttribute("values", values);
        model.addAttribute("submissionId", submissionId);
        addListFieldAttributes(model, form);
        return "forms/Entry";
    }

    @PreAuthorize("@authz.can('FORM_' + #id, 'EDIT')")
    @PostMapping("/{id}/entry/{submissionId}")
    public String updateEntry(@PathVariable Long id, @PathVariable Long submissionId, HttpServletRequest request) {
        FormDefinition form = formDefinitionService.getForm(id);
        requireEntryAccess(id, submissionId, "EDIT");
        Map<String, Object> values = parseEntryValues(request, form.getActiveFields());
        submissionStoreRouter.update(form, form.getActiveFields(), submissionId, values);
        return "redirect:/custom-forms/" + id + "/view";
    }

    @PreAuthorize("@authz.can('FORM_' + #id, 'DELETE')")
    @PostMapping("/{id}/entry/{submissionId}/delete")
    public String deleteEntry(@PathVariable Long id, @PathVariable Long submissionId) {
        FormDefinition form = formDefinitionService.getForm(id);
        requireEntryAccess(id, submissionId, "DELETE");
        submissionStoreRouter.delete(form, submissionId);
        formSubmissionRepository.deleteById(submissionId);
        return "redirect:/custom-forms/" + id + "/view";
    }

    /**
     * Permission is checked on the form in the URL, so an entry id from any other form must be
     * refused before it is read, changed or deleted. A user whose permission is limited to their
     * own records is also refused anyone else's entry.
     */
    private void requireEntryAccess(Long formId, Long submissionId, String action) {
        FormSubmission entry = formSubmissionRepository.findOnForm(submissionId, formId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Entry not found on this form."));
        Long ownerId = entry.getCreatedBy() == null ? null : entry.getCreatedBy().getUserId();
        permissionGuard.require("FORM_" + formId, action, ownerId);
    }

    /** The user id to limit a list to when the permission only covers their own records, otherwise null. */
    private Long ownerFilter(Long formId, String action) {
        Long userId = currentUserProvider.currentUserId();
        return authorizationService.scopeFor(userId, "FORM_" + formId, action) == PermissionScope.ALL ? null : userId;
    }

    /** Dropdown values (or a "master missing" message) for each list field, plus whether a required one blocks entry. */
    private void addListFieldAttributes(Model model, FormDefinition form) {
        Map<String, MasterRefService.FieldOptions> fieldOptions = new HashMap<>();
        String blocked = null;
        for (FormField field : form.getActiveFields()) {
            if (field.getType() != FieldType.MASTER_REF) {
                continue;
            }
            MasterRefService.FieldOptions options = masterRefService.optionsFor(field);
            fieldOptions.put(field.getFieldKey(), options);
            if (options.getError() != null && field.isRequired() && blocked == null) {
                blocked = field.getLabel() + " is required, but its list is unavailable. " + options.getError();
            }
        }
        model.addAttribute("fieldOptions", fieldOptions);
        model.addAttribute("blockedReason", blocked);
    }

    private List<FieldType> fieldTypesForDesigner() {
        return List.of(FieldType.TEXT, FieldType.NUMBER, FieldType.DECIMAL, FieldType.DATE,
                FieldType.BOOLEAN, FieldType.MASTER_REF, FieldType.FILE);
    }

    /** Designer form posts field_key[]/field_label[]/field_type[]/field_required[] as parallel arrays. */
    private List<FormField> parseDesignerFields(HttpServletRequest request) {
        String[] keys = request.getParameterValues("field_key");
        String[] labels = request.getParameterValues("field_label");
        String[] types = request.getParameterValues("field_type");
        String[] required = request.getParameterValues("field_required");
        String[] configs = request.getParameterValues("field_config");
        String[] uploadTokens = request.getParameterValues("field_upload");
        List<FormField> fields = new ArrayList<>();
        if (keys == null) {
            return fields;
        }
        for (int i = 0; i < keys.length; i++) {
            if (keys[i] == null || keys[i].isBlank()) {
                continue;
            }
            FormField field = new FormField();
            field.setFieldKey(keys[i].trim().toLowerCase().replace(' ', '_'));
            field.setLabel(labels[i]);
            field.setType(FieldType.valueOf(types[i]));
            field.setRequired("true".equals(required[i]) || "on".equals(required[i]));
            field.setSortOrder(i);
            if (configs != null && i < configs.length && !configs[i].isBlank()) {
                field.setConfig(configs[i]);
            }
            if (uploadTokens != null && i < uploadTokens.length) {
                field.setUploadToken(uploadTokens[i]);
            }
            fields.add(field);
        }
        return fields;
    }

    private Map<String, Object> parseEntryValues(HttpServletRequest request, List<FormField> fields) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (FormField field : fields) {
            String raw = request.getParameter("f_" + field.getFieldKey());
            if (raw == null || raw.isBlank()) {
                continue;
            }
            if (field.getType() == FieldType.MASTER_REF && "others".equalsIgnoreCase(raw.trim())) {
                // "Others" opens a text box on the entry page; keep what was typed with the choice
                String other = request.getParameter("f_" + field.getFieldKey() + "__other");
                if (other != null && !other.isBlank()) {
                    raw = "Others: " + other.trim();
                }
            }
            values.put(field.getFieldKey(), convert(raw, field.getType()));
        }
        return values;
    }

    private Object convert(String raw, FieldType type) {
        return switch (type) {
            case NUMBER -> Long.parseLong(raw);
            case DECIMAL -> new BigDecimal(raw);
            case DATE -> LocalDate.parse(raw);
            case BOOLEAN -> "on".equals(raw) || "true".equals(raw);
            case TEXT, DROPDOWN, MASTER_REF, FILE, CALCULATED -> raw;
        };
    }
}
