package com.notes.notes.service.tasks;

import com.notes.notes.dto.tasks.TemplateDTO;
import com.notes.notes.entity.auth.User;
import com.notes.notes.entity.tasks.Task;
import com.notes.notes.entity.tasks.TaskTemplate;
import jakarta.transaction.Transactional;

import java.util.*;

public interface TaskTemplateService {

    public List<TaskTemplate> findAll();

    public TaskTemplate findById(Long id);

    public TaskTemplate findByName(String name);

    public TaskTemplate createTaskTemplate(TemplateDTO dto, User creator);

    public void deleteTaskTemplateById(Long id);

    public TaskTemplate deactivate(Long id);

    @Transactional
    TaskTemplate activateTask(Long id);

    void calculateAndSetNextRunDate(TaskTemplate template);
}
