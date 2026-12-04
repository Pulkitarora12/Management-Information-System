package com.notes.notes.service.forms;

import com.notes.notes.entity.forms.FieldType;
import com.notes.notes.entity.forms.FormDefinition;
import com.notes.notes.entity.forms.FormField;
import com.notes.notes.entity.forms.FormLayout;
import com.notes.notes.entity.forms.StorageType;
import com.notes.notes.entity.permissions.ResourceType;
import com.notes.notes.repository.forms.FormDefinitionRepository;
import com.notes.notes.repository.forms.FormFieldRepository;
import com.notes.notes.security.permissions.PermissionGuard;
import com.notes.notes.service.forms.storage.SubmissionStoreRouter;
import com.notes.notes.service.permissions.ResourceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;

/**
 * Creating a form: save its definition + fields, auto-register it as a resource
 * (D2 - "every new custom form auto-registers as a resource"), then tell the
 * chosen storage strategy to provision whatever it needs (D10).
 */
@Service
@RequiredArgsConstructor
public class FormDefinitionService {

    private final FormDefinitionRepository formDefinitionRepository;
    private final FormFieldRepository formFieldRepository;
    private final ResourceService resourceService;
    private final SubmissionStoreRouter submissionStoreRouter;
    private final MasterRefService masterRefService;
    private final PermissionGuard permissionGuard;

    @Transactional
    public FormDefinition createForm(String formKey, String name, String description,
                                      StorageType storageType, List<FormField> fields) {
        return createForm(formKey, name, description, storageType, fields, FormLayout.VERTICAL);
    }

    @Transactional
    public FormDefinition createForm(String formKey, String name, String description,
                                      StorageType storageType, List<FormField> fields, FormLayout layout) {
        FormDefinition form = new FormDefinition();
        form.setFormKey(formKey);
        form.setName(name);
        form.setDescription(description);
        form.setStorageType(storageType);
        form.setLayout(layout == null ? FormLayout.VERTICAL : layout);
        for (FormField field : fields) {
            field.setForm(form);
            form.getFields().add(field);
        }
        // resource_id is nullable precisely so the form can be saved once to get an id,
        // then register the real FORM_<id> resource (D2) using that id.
        FormDefinition saved = formDefinitionRepository.save(form);

        var resource = resourceService.registerResource(saved.resourceKey(), name, ResourceType.FORM);
        saved.setResource(resource);
        formDefinitionRepository.save(saved);

        submissionStoreRouter.onFormCreated(saved, saved.getFields());
        return saved;
    }

    /**
     * Creates a form from the designer screen. Beyond {@link #createForm}, it checks each
     * list field's source and saves any master uploaded for a field together with the form,
     * so nothing is stored if the form is never created.
     *
     * @param uploads staged uploaded masters, keyed by field key
     */
    @Transactional
    public FormDefinition createFormWithMasters(String formKey, String name, String description,
                                                 StorageType storageType, List<FormField> fields,
                                                 Map<String, MasterRefService.ParsedMaster> uploads,
                                                 FormLayout layout) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Form name is required.");
        }
        if (fields.isEmpty()) {
            throw new IllegalArgumentException("Add at least one field.");
        }
        if (formDefinitionRepository.findByFormKey(formKey).isPresent()) {
            throw new IllegalArgumentException("A form with the key \"" + formKey + "\" already exists.");
        }
        Set<String> keys = new HashSet<>();
        for (FormField field : fields) {
            if (!field.getFieldKey().matches("[a-z0-9_]+")) {
                throw new IllegalArgumentException("Field key \"" + field.getFieldKey()
                        + "\" may only contain lowercase letters, numbers and underscores.");
            }
            if (!keys.add(field.getFieldKey())) {
                throw new IllegalArgumentException("Field key \"" + field.getFieldKey() + "\" is used twice.");
            }
        }
        prepareListFields(fields, uploads);
        createUploadedMasters(fields, uploads);
        return createForm(formKey, name, description, storageType, fields, layout);
    }

    /** Validates list fields; every other field type carries no config. */
    private void prepareListFields(List<FormField> fields, Map<String, MasterRefService.ParsedMaster> uploads) {
        for (FormField field : fields) {
            if (field.getType() == FieldType.DROPDOWN) {
                throw new IllegalArgumentException(
                        "Use the list field for \"" + field.getLabel() + "\" (master or typed options).");
            }
            if (field.getType() == FieldType.MASTER_REF) {
                field.setConfig(masterRefService.validateConfig(field, uploads.get(field.getFieldKey())));
            } else {
                field.setConfig(null);
            }
        }
    }

    /**
     * Saves the masters uploaded for these fields; only called once everything else has validated.
     * The same master uploaded for several fields is stored once, and every one of those fields
     * refers to it by name. Two different files that share a master name are rejected, because
     * it is unclear which one is meant.
     */
    private void createUploadedMasters(List<FormField> fields, Map<String, MasterRefService.ParsedMaster> uploads) {
        Map<String, MasterRefService.ParsedMaster> saved = new java.util.HashMap<>();
        for (FormField field : fields) {
            MasterRefService.ParsedMaster parsed = uploads.get(field.getFieldKey());
            if (parsed == null || field.getType() != FieldType.MASTER_REF) {
                continue;
            }
            MasterRefService.ParsedMaster already = saved.get(parsed.name());
            if (already != null) {
                if (!already.equals(parsed)) {
                    throw new IllegalArgumentException("Two different files were uploaded for a master named \""
                            + parsed.name() + "\". Upload the same file for both fields, or rename one master.");
                }
                continue;   // identical upload: reuse the master already saved for this form
            }
            permissionGuard.requireCreate("MASTERS");
            masterRefService.createMaster(parsed);
            saved.put(parsed.name(), parsed);
        }
    }

    /**
     * "Deletes" a form without removing anything: the form and its permissions are marked inactive,
     * so it disappears from the list and its pages stop opening, while the entries, the field list
     * and the per-form table stay in the database.
     */
    @Transactional
    public void deleteForm(Long id) {
        FormDefinition form = getForm(id);
        form.setActive(false);
        formDefinitionRepository.save(form);
        resourceService.deactivateResource(form.resourceKey());
    }

    public FormDefinition getForm(Long id) {
        return formDefinitionRepository.findById(id)
                .filter(FormDefinition::isActive)
                .orElseThrow(() -> new IllegalArgumentException("Form not found: " + id));
    }

    public List<FormDefinition> listActiveForms() {
        return formDefinitionRepository.findAll().stream().filter(FormDefinition::isActive).toList();
    }
    /** One existing field's edited values from the Edit Form screen. */
    public record ExistingFieldUpdate(Long fieldId, String label, boolean required, boolean remove, String config) {
    }

    /**
     * Edits a form after creation: rename it, change labels / required flags, remove fields
     * and add new ones. A field's key and type never change, and a removed field is only
     * hidden (its column and data stay), so no existing entry is ever lost. A new field gets a
     * real column through the form's storage strategy.
     */
    @Transactional
    public FormDefinition updateForm(Long id, String name, String description,
                                      List<ExistingFieldUpdate> existing, List<FormField> newFields,
                                      Map<String, MasterRefService.ParsedMaster> uploads, FormLayout layout) {
        FormDefinition form = getForm(id);
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Form name is required.");
        }
        form.setName(name.trim());
        form.setDescription(description == null || description.isBlank() ? null : description.trim());
        if (layout != null) {
            form.setLayout(layout);
        }
        if (form.getResource() != null) {
            form.getResource().setName(form.getName());
        }

        boolean structureChanged = false;
        for (ExistingFieldUpdate update : existing) {
            FormField field = form.getFields().stream()
                    .filter(f -> f.getId().equals(update.fieldId()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Field not found on this form."));
            if (update.label() == null || update.label().isBlank()) {
                throw new IllegalArgumentException("Every field needs a label.");
            }
            field.setLabel(update.label().trim());
            field.setRequired(update.required());
            // Only a list made of typed options can be changed here; a master-based list is managed
            // through its master, so a posted config for any other field is refused.
            String postedConfig = update.config();
            if (postedConfig != null && !postedConfig.isBlank()) {
                if (!masterRefService.isOptionsSource(field)) {
                    throw new IllegalArgumentException(
                            "The list for \"" + field.getLabel() + "\" comes from a master and can't be changed here.");
                }
                if (!update.remove()) {
                    FormField probe = new FormField();
                    probe.setLabel(field.getLabel());
                    probe.setConfig(postedConfig);
                    String normalized = masterRefService.validateConfig(probe, null);
                    if (!masterRefService.isOptionsConfig(normalized)) {
                        throw new IllegalArgumentException(
                                "The list for \"" + field.getLabel() + "\" can only keep typed options.");
                    }
                    field.setConfig(normalized);
                }
            }
            if (update.remove() && field.isActive()) {
                field.setActive(false);
                field.setRequired(false);
                structureChanged = true;
            }
        }

        Set<String> usedKeys = new HashSet<>();
        form.getFields().forEach(f -> usedKeys.add(f.getFieldKey()));
        for (FormField field : newFields) {
            String key = field.getFieldKey();
            if (!key.matches("[a-z0-9_]+")) {
                throw new IllegalArgumentException(
                        "Field key \"" + key + "\" may only contain lowercase letters, numbers and underscores.");
            }
            if (field.getLabel() == null || field.getLabel().isBlank()) {
                throw new IllegalArgumentException("Every field needs a label.");
            }
            if (field.getType() == null || field.getType() == FieldType.CALCULATED) {
                throw new IllegalArgumentException("Field type is not allowed for \"" + key + "\".");
            }
            if (!usedKeys.add(key)) {
                throw new IllegalArgumentException(
                        "Field key \"" + key + "\" is already used on this form (including removed fields).");
            }
        }
        prepareListFields(newFields, uploads);
        createUploadedMasters(newFields, uploads);

        int nextSort = form.getFields().stream().mapToInt(FormField::getSortOrder).max().orElse(-1) + 1;
        for (FormField field : newFields) {
            field.setForm(form);
            field.setActive(true);
            field.setSortOrder(nextSort++);
            form.getFields().add(field);
            formFieldRepository.saveAndFlush(field);
            try {
                submissionStoreRouter.onFieldAdded(form, field);
            } catch (RuntimeException e) {
                form.getFields().remove(field);
                formFieldRepository.flush();
                throw e;
            }
            structureChanged = true;
        }

        if (form.getFields().stream().noneMatch(FormField::isActive)) {
            throw new IllegalArgumentException("A form needs at least one field.");
        }
        if (structureChanged) {
            form.setVersion(form.getVersion() + 1);
        }
        return formDefinitionRepository.save(form);
    }
}
