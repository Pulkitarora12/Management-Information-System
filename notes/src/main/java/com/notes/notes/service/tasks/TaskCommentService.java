package com.notes.notes.service.tasks;

import com.notes.notes.entity.auth.User;
import com.notes.notes.entity.tasks.Task;
import com.notes.notes.entity.tasks.TaskComment;

import java.util.List;

public interface TaskCommentService {

    // Add a comment to a task
    TaskComment addComment(Task task, User sender, String content, String attachmentUrl);

    // Fetch all comments of a task (oldest first)
    List<TaskComment> getCommentsByTask(Task task);
}
