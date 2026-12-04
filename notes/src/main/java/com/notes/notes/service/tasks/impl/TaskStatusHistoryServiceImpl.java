package com.notes.notes.service.tasks.impl;

import com.notes.notes.entity.tasks.Task;
import com.notes.notes.entity.tasks.TaskStatusHistory;
import com.notes.notes.repository.tasks.TaskStatusHistoryRepository;
import com.notes.notes.service.tasks.TaskStatusHistoryService;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class TaskStatusHistoryServiceImpl implements TaskStatusHistoryService {

    private final TaskStatusHistoryRepository taskStatusHistoryRepository;

    public TaskStatusHistoryServiceImpl(TaskStatusHistoryRepository taskStatusHistoryRepository) {
        this.taskStatusHistoryRepository = taskStatusHistoryRepository;
    }

    @Override
    public List<TaskStatusHistory> getHistoryByTask(Task task) {
        return taskStatusHistoryRepository.findByTaskOrderByTimestampDesc(task);
    }
}
