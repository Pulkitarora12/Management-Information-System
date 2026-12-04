package com.notes.notes.controller.forms;

import com.notes.notes.entity.auth.AppRole;
import com.notes.notes.entity.auth.Role;
import com.notes.notes.entity.auth.User;
import com.notes.notes.entity.forms.FormDefinition;
import com.notes.notes.entity.permissions.PermissionScope;
import com.notes.notes.security.services.UserDetailsImpl;
import com.notes.notes.service.auth.UserService;
import com.notes.notes.service.forms.FormDefinitionService;
import com.notes.notes.service.forms.storage.SubmissionStoreRouter;
import com.notes.notes.service.permissions.AuthorizationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Changing a form's design needs EDIT with scope ALL; goes through the real security rules and pages. */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class CustomFormsDesignAccessTest {

    @Autowired
    private MockMvc mvc;
    @MockBean
    private FormDefinitionService forms;
    @MockBean
    private SubmissionStoreRouter store;
    @MockBean
    private AuthorizationService authorization;
    @MockBean
    private UserService users;

    private UserDetailsImpl principal;

    @BeforeEach
    void setUp() {
        Role role = new Role();
        role.setRoleName(AppRole.ROLE_USER);
        User me = new User();
        me.setUserId(7L);
        me.setUserName("me");
        me.setEmail("me@example.test");
        me.setPassword("x");
        me.setRole(role);
        principal = UserDetailsImpl.build(me);
        when(users.findByUsername("me")).thenReturn(me);

        FormDefinition form = new FormDefinition();
        form.setId(1L);
        form.setName("Visits");
        form.setFormKey("visits");
        when(forms.getForm(1L)).thenReturn(form);
        when(forms.listActiveForms()).thenReturn(List.of(form));
    }

    @Test
    void ownScopeCannotOpenOrSaveTheDesignAndSeesNoButton() throws Exception {
        grant(PermissionScope.OWN);
        assertThat(status(get("/custom-forms/1/edit"))).isEqualTo(403);
        assertThat(status(post("/custom-forms/1/edit").param("name", "Changed"))).isEqualTo(403);
        verify(forms, never()).updateForm(any(), any(), any(), any(), any(), any(), any());
        assertThat(page("/custom-forms")).contains("Visits").doesNotContain("/custom-forms/1/edit");
        assertThat(page("/custom-forms/1/view")).doesNotContain("/custom-forms/1/edit");
    }

    @Test
    void allScopeCanOpenTheDesignAndSeesTheButton() throws Exception {
        grant(PermissionScope.ALL);
        assertThat(status(get("/custom-forms/1/edit"))).isEqualTo(200);
        assertThat(page("/custom-forms")).contains("/custom-forms/1/edit");
        assertThat(page("/custom-forms/1/view")).contains("/custom-forms/1/edit");
    }

    private void grant(PermissionScope scope) {
        when(authorization.can(any(), any(), any())).thenReturn(true);
        when(authorization.scopeFor(any(), any(), any())).thenReturn(scope);
    }

    private int status(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.with(user(principal))).andReturn().getResponse().getStatus();
    }

    private String page(String url) throws Exception {
        var response = mvc.perform(get(url).with(user(principal))).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        return response.getContentAsString();
    }
}
