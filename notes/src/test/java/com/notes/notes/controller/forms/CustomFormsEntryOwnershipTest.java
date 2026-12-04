package com.notes.notes.controller.forms;

import com.notes.notes.entity.auth.User;
import com.notes.notes.entity.forms.FormDefinition;
import com.notes.notes.entity.forms.FormSubmission;
import com.notes.notes.entity.permissions.PermissionScope;
import com.notes.notes.repository.auth.UserRepository;
import com.notes.notes.repository.forms.FormSubmissionRepository;
import com.notes.notes.security.permissions.PermissionGuard;
import com.notes.notes.security.services.CurrentUserProvider;
import com.notes.notes.service.forms.FormDefinitionService;
import com.notes.notes.service.forms.MasterRefService;
import com.notes.notes.service.forms.storage.QuerySpec;
import com.notes.notes.service.forms.storage.SubmissionStoreRouter;
import com.notes.notes.service.permissions.AuthorizationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.ui.ConcurrentModel;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

/**
 * Entry-level access on custom forms: an entry id must belong to the form in the URL, and a
 * permission limited to OWN records must not reach anyone else's.
 */
class CustomFormsEntryOwnershipTest {

    private static final Long FORM_ID = 1L;
    private static final String RESOURCE = "FORM_1";
    private static final Long ME = 7L;
    private static final Long SOMEONE_ELSE = 8L;
    private static final Long MY_ENTRY = 10L;
    private static final Long THEIR_ENTRY = 11L;
    private static final Long OTHER_FORMS_ENTRY = 99L;

    private final FormDefinitionService forms = mock(FormDefinitionService.class);
    private final SubmissionStoreRouter store = mock(SubmissionStoreRouter.class);
    private final FormSubmissionRepository submissions = mock(FormSubmissionRepository.class);
    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    private final AuthorizationService authorization = mock(AuthorizationService.class);
    private final CustomFormsController controller = new CustomFormsController(forms, mock(MasterRefService.class),
            store, submissions, currentUser, mock(UserRepository.class), authorization,
            new PermissionGuard(authorization, currentUser));

    @BeforeEach
    void setUp() {
        FormDefinition form = new FormDefinition();
        form.setId(FORM_ID);
        form.setFormKey("visits");
        when(forms.getForm(FORM_ID)).thenReturn(form);
        when(currentUser.currentUserId()).thenReturn(ME);
        when(submissions.findOnForm(MY_ENTRY, FORM_ID)).thenReturn(Optional.of(entryBy(ME)));
        when(submissions.findOnForm(THEIR_ENTRY, FORM_ID)).thenReturn(Optional.of(entryBy(SOMEONE_ELSE)));
        when(submissions.findOnForm(OTHER_FORMS_ENTRY, FORM_ID)).thenReturn(Optional.empty());
    }

    @Test
    void entryOfAnotherFormIsNotFound() {
        grant(PermissionScope.ALL);
        assertNotFound(() -> controller.deleteEntry(FORM_ID, OTHER_FORMS_ENTRY));
        assertNotFound(() -> controller.editEntryForm(FORM_ID, OTHER_FORMS_ENTRY, new ConcurrentModel()));
        assertNotFound(() -> controller.updateEntry(FORM_ID, OTHER_FORMS_ENTRY, new MockHttpServletRequest()));
        verify(submissions, never()).deleteById(any());
        verifyNoInteractions(store);
    }

    @Test
    void ownScopeCannotTouchAnotherUsersEntry() {
        grant(PermissionScope.OWN);
        assertDenied(() -> controller.deleteEntry(FORM_ID, THEIR_ENTRY));
        assertDenied(() -> controller.editEntryForm(FORM_ID, THEIR_ENTRY, new ConcurrentModel()));
        assertDenied(() -> controller.updateEntry(FORM_ID, THEIR_ENTRY, new MockHttpServletRequest()));
        verify(submissions, never()).deleteById(any());
        verifyNoInteractions(store);
    }

    @Test
    void ownScopeCanDeleteItsOwnEntry() {
        grant(PermissionScope.OWN);
        controller.deleteEntry(FORM_ID, MY_ENTRY);
        verify(submissions).deleteById(MY_ENTRY);
    }

    @Test
    void allScopeCanDeleteAnotherUsersEntry() {
        grant(PermissionScope.ALL);
        controller.deleteEntry(FORM_ID, THEIR_ENTRY);
        verify(submissions).deleteById(THEIR_ENTRY);
    }

    @Test
    void ownScopeListsAndExportsOnlyOwnEntries() throws Exception {
        grant(PermissionScope.OWN);
        controller.viewSubmissions(FORM_ID, new ConcurrentModel());
        controller.exportSubmissions(FORM_ID);
        assertThat(ownerFilters(2)).containsOnly(ME);
    }

    @Test
    void allScopeListsEveryEntry() {
        grant(PermissionScope.ALL);
        controller.viewSubmissions(FORM_ID, new ConcurrentModel());
        assertThat(ownerFilters(1)).containsOnlyNulls();
    }

    private java.util.List<Long> ownerFilters(int queries) {
        ArgumentCaptor<QuerySpec> spec = ArgumentCaptor.forClass(QuerySpec.class);
        verify(store, times(queries)).query(any(), anyList(), spec.capture());
        return spec.getAllValues().stream().map(QuerySpec::getOwnerId).toList();
    }

    private void grant(PermissionScope scope) {
        for (String action : new String[]{"VIEW", "EDIT", "DELETE", "EXPORT"}) {
            when(authorization.scopeFor(ME, RESOURCE, action)).thenReturn(scope);
        }
    }

    private static FormSubmission entryBy(Long userId) {
        User user = new User();
        user.setUserId(userId);
        FormSubmission entry = new FormSubmission();
        entry.setCreatedBy(user);
        return entry;
    }

    private static void assertNotFound(Runnable call) {
        assertThatThrownBy(call::run).isInstanceOf(ResponseStatusException.class).hasMessageContaining("404");
    }

    private static void assertDenied(Runnable call) {
        assertThatThrownBy(call::run).isInstanceOf(AccessDeniedException.class);
    }
}
