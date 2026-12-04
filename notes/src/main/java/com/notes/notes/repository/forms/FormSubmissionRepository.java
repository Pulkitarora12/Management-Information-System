package com.notes.notes.repository.forms;

import com.notes.notes.entity.forms.FormSubmission;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface FormSubmissionRepository extends JpaRepository<FormSubmission, Long> {

    /** One entry of one form with its submitter loaded; empty if the entry belongs to another form. */
    @Query("select s from FormSubmission s left join fetch s.createdBy where s.id = :id and s.form.id = :formId")
    Optional<FormSubmission> findOnForm(@Param("id") Long id, @Param("formId") Long formId);

    /** Every submission of one form with its submitter loaded, for the entries list and the export. */
    @Query("select s from FormSubmission s left join fetch s.createdBy where s.form.id = :formId")
    List<FormSubmission> findByFormIdWithCreator(@Param("formId") Long formId);
}
