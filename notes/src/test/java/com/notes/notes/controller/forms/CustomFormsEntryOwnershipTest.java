package com.notes.notes.controller.forms;

import com.notes.notes.entity.forms.FormDefinition;
import com.notes.notes.repository.auth.UserRepository;
import com.notes.notes.repository.forms.FormSubmissionRepository;
import com.notes.notes.security.services.CurrentUserProvider;
import com.notes.notes.service.forms.FormDefinitionService;
import com.notes.notes.service.forms.MasterRefService;
import com.notes.notes.service.forms.storage.SubmissionStoreRouter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ConcurrentModel;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/** An entry id in the URL must belong to the form in the URL, since permission is checked on that form. */
class CustomFormsEntryOwnershipTest {

    private static final Long FORM_ID = 1L;
    private static final Long OTHER_FORMS_ENTRY = 99L;

    private final FormDefinitionService forms = mock(FormDefinitionService.class);
    private final SubmissionStoreRouter store = mock(SubmissionStoreRouter.class);
    private final FormSubmissionRepository submissions = mock(FormSubmissionRepository.class);
    private final CustomFormsController controller = new CustomFormsController(forms, mock(MasterRefService.class),
            store, submissions, mock(CurrentUserProvider.class), mock(UserRepository.class));

    @BeforeEach
    void entryBelongsToAnotherForm() {
        when(forms.getForm(FORM_ID)).thenReturn(new FormDefinition());
        when(submissions.existsByIdAndForm_Id(OTHER_FORMS_ENTRY, FORM_ID)).thenReturn(false);
    }

    @Test
    void cannotDeleteAnotherFormsEntry() {
        assertNotFound(() -> controller.deleteEntry(FORM_ID, OTHER_FORMS_ENTRY));
        verify(submissions, never()).deleteById(any());
        verifyNoInteractions(store);
    }

    @Test
    void cannotOpenAnotherFormsEntry() {
        assertNotFound(() -> controller.editEntryForm(FORM_ID, OTHER_FORMS_ENTRY, new ConcurrentModel()));
        verifyNoInteractions(store);
    }

    @Test
    void cannotUpdateAnotherFormsEntry() {
        assertNotFound(() -> controller.updateEntry(FORM_ID, OTHER_FORMS_ENTRY, new MockHttpServletRequest()));
        verifyNoInteractions(store);
    }

    private static void assertNotFound(Runnable call) {
        assertThatThrownBy(call::run).isInstanceOf(ResponseStatusException.class).hasMessageContaining("404");
    }
}
