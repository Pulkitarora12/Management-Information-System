package com.notes.notes.service.forms.storage;

import com.notes.notes.entity.forms.StorageType;
import com.notes.notes.service.forms.storage.relational.RelationalSubmissionStore;
import org.springframework.beans.factory.annotation.Autowired;

class RelationalSubmissionStoreContractTest extends AbstractSubmissionStoreContractTest {

    @Autowired
    private RelationalSubmissionStore relationalSubmissionStore;

    @Override
    protected SubmissionStore store() {
        return relationalSubmissionStore;
    }

    @Override
    protected StorageType storageType() {
        return StorageType.RELATIONAL;
    }
}
