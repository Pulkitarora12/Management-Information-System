package com.notes.notes.repository.tasks;

import com.notes.notes.entity.auth.User;
import com.notes.notes.entity.tasks.Task;
import com.notes.notes.entity.tasks.TaskTemplate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface TaskRepository extends JpaRepository<Task, Long> {

    // 1. Find all tasks created by a specific user (For "Created by Me" tab)
    List<Task> findByCreator(User creator);

    // 2. Find a task by its unique Task Number (For Search functionality)
    Optional<Task> findByTaskNo(String taskNo);

    // 3. Find tasks by status (Optional, useful for filters like "Show all Closed tasks")
    List<Task> findByStatus(Task.TaskStatus status);

    List<Task> findBySourceTemplate(TaskTemplate template);
}