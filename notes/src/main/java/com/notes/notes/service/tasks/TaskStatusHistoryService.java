package com.notes.notes.service.tasks;

import com.notes.notes.entity.tasks.Task;
import com.notes.notes.entity.tasks.TaskStatusHistory;

import java.util.List;

public interface TaskStatusHistoryService {

    // Fetch status history of a task (latest first)
    List<TaskStatusHistory> getHistoryByTask(Task task);
}
