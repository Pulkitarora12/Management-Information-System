package com.notes.notes.service.forms.storage;

import com.notes.notes.entity.forms.StorageType;
import com.notes.notes.service.forms.storage.eav.EavSubmissionStore;
import org.springframework.beans.factory.annotation.Autowired;

class EavSubmissionStoreContractTest extends AbstractSubmissionStoreContractTest {

    @Autowired
    private EavSubmissionStore eavSubmissionStore;

    @Override
    protected SubmissionStore store() {
        return eavSubmissionStore;
    }

    @Override
    protected StorageType storageType() {
        return StorageType.EAV;
    }
}
