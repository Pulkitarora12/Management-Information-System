package com.notes.notes.forms.service;

import com.notes.notes.forms.entity.FormDefinition;
import com.notes.notes.forms.entity.FieldType;
import com.notes.notes.forms.entity.FormField;
import com.notes.notes.forms.entity.StorageType;
import com.notes.notes.forms.repository.FormDefinitionRepository;
import com.notes.notes.forms.repository.FormFieldRepository;
import com.notes.notes.forms.storage.SubmissionStoreRouter;
import com.notes.notes.rbac.entity.ResourceType;
import com.notes.notes.rbac.service.ResourceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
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

    @Transactional
    public FormDefinition createForm(String formKey, String name, String description,
                                      StorageType storageType, List<FormField> fields) {
        FormDefinition form = new FormDefinition();
        form.setFormKey(formKey);
        form.setName(name);
        form.setDescription(description);
        form.setStorageType(storageType);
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

    public FormDefinition getForm(Long id) {
        return formDefinitionRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Form not found: " + id));
    }

    public List<FormDefinition> listActiveForms() {
        return formDefinitionRepository.findAll().stream().filter(FormDefinition::isActive).toList();
    }
    /** One existing field's edited values from the Edit Form screen. */
    public record ExistingFieldUpdate(Long fieldId, String label, boolean required, boolean remove) {
    }

    /**
     * Edits a form after creation: rename it, change labels / required flags, remove fields
     * and add new ones. A field's key and type never change, and a removed field is only
     * hidden (its column and data stay), so no existing entry is ever lost. A new field gets a
     * real column through the form's storage strategy.
     */
    @Transactional
    public FormDefinition updateForm(Long id, String name, String description,
                                      List<ExistingFieldUpdate> existing, List<FormField> newFields) {
        FormDefinition form = getForm(id);
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Form name is required.");
        }
        form.setName(name.trim());
        form.setDescription(description == null || description.isBlank() ? null : description.trim());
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
            if (update.remove() && field.isActive()) {
                field.setActive(false);
                field.setRequired(false);
                structureChanged = true;
            }
        }

        Set<String> usedKeys = new HashSet<>();
        form.getFields().forEach(f -> usedKeys.add(f.getFieldKey()));
        int nextSort = form.getFields().stream().mapToInt(FormField::getSortOrder).max().orElse(-1) + 1;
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
