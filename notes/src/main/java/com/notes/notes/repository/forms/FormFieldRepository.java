package com.notes.notes.repository.forms;

import com.notes.notes.entity.forms.FormField;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FormFieldRepository extends JpaRepository<FormField, Long> {
    List<FormField> findByForm_IdOrderBySortOrderAsc(Long formId);
}
