package com.simmeeting.repository;

import com.simmeeting.exception.StorageException;
import com.simmeeting.model.Meeting;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Repository 模式：会议记录存储抽象。草稿保存到 drafts/，正式记录保存为 meeting_yyyyMMdd_HHmmss.json/.txt。
 */
public interface MeetingRepository {
    void saveDraft(Meeting meeting) throws StorageException;

    void deleteDraft(String meetingId);

    void saveFinal(Meeting meeting) throws StorageException;

    List<Meeting> findAll() throws StorageException;

    Optional<Meeting> findById(String id) throws StorageException;

    Path jsonPathOf(Meeting meeting);

    Path textPathOf(Meeting meeting);
}
