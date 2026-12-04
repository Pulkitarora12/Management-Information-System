package com.notes.notes.service.forms.storage;

import com.notes.notes.entity.forms.StorageType;
import com.notes.notes.service.forms.storage.json.JsonSubmissionStore;
import org.springframework.beans.factory.annotation.Autowired;

class JsonSubmissionStoreContractTest extends AbstractSubmissionStoreContractTest {

    @Autowired
    private JsonSubmissionStore jsonSubmissionStore;

    @Override
    protected SubmissionStore store() {
        return jsonSubmissionStore;
    }

    @Override
    protected StorageType storageType() {
        return StorageType.JSON;
    }
}
