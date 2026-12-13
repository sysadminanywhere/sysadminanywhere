package com.sysadminanywhere.views.management;

import com.sysadminanywhere.client.directory.LdapCatalogClient;
import com.sysadminanywhere.common.directory.dto.FreeIpaGroupSettings;
import com.sysadminanywhere.common.directory.dto.OpenLdapDescriptionDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapUserDto;
import com.sysadminanywhere.common.directory.model.GroupEntry;
import com.sysadminanywhere.config.I18nConfiguration;
import com.sysadminanywhere.service.DirectoryBrowseService.LdapCatalog;
import com.sysadminanywhere.service.GroupsService;
import com.sysadminanywhere.service.DirectoryBrowseService.EntraCatalog;
import com.sysadminanywhere.service.EntraGraphService;
import com.sysadminanywhere.service.LocaleService;
import com.sysadminanywhere.views.management.groups.UpdateGroupDialog;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.textfield.TextField;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DirectoryEditorTest {
    private final LdapCatalogClient client = mock(LdapCatalogClient.class);
    private final Runnable refresh = mock(Runnable.class);

    private Dialog edit(String provider, boolean group) {
        return new LdapEntryEditor(new LdapCatalog(client, provider), key -> key, refresh).build(group, "test");
    }

    private static Stream<Component> children(Component component) {
        return Stream.concat(Stream.of(component), component.getChildren().flatMap(DirectoryEditorTest::children));
    }

    private static TextField field(Dialog dialog, String label) {
        return children(dialog).filter(TextField.class::isInstance).map(TextField.class::cast)
                .filter(f -> f.getLabel().equals(label)).findFirst().orElseThrow();
    }

    private static Button button(Dialog dialog, String label) {
        return dialog.getFooter().getElement().getChildren().flatMap(e -> e.getComponent().stream()).filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.getText().equals(label)).findFirst().orElseThrow();
    }

    private static String error(Dialog dialog) {
        return children(dialog).filter(Span.class::isInstance).map(Span.class::cast)
                .filter(Span::isVisible).findFirst().orElseThrow().getText();
    }

    @Test
    void entraEditValidatesDisplayNameAndPreservesDeniedDraft() {
        var graph = mock(EntraGraphService.class);
        var original = new EntraGraphService.EditableEntry(true, java.util.UUID.randomUUID(),
                Map.of("displayName", "Team", "description", "old"));
        var dialog = EntraEntryEditor.build(new EntraCatalog(graph), original, key -> key, refresh);
        var name = field(dialog, "update_user_dialog.display_name");
        name.setValue(" ");
        button(dialog, "common.save").click();
        assertEquals("catalog.name_required", error(dialog));
        verifyNoInteractions(graph);
        name.setValue("Team");
        field(dialog, "update_group_dialog.description").setValue("draft");
        doThrow(new org.springframework.security.access.AccessDeniedException("denied"))
                .when(graph).update(original, Map.of("displayName", "Team", "description", "draft"));
        button(dialog, "common.save").click();
        assertEquals("entra.edit_unavailable", error(dialog));
        assertEquals("draft", field(dialog, "update_group_dialog.description").getValue());
        verifyNoInteractions(refresh);
    }

    @Test
    void failedActiveDirectoryWriteDoesNotChangeCard() {
        var service = mock(GroupsService.class);
        var locale = mock(LocaleService.class);
        when(locale.getCurrentLocale()).thenReturn(Locale.ENGLISH);
        var group = new GroupEntry();
        group.setCn("test");
        group.setDescription("original");
        when(service.update(any())).thenThrow(new IllegalArgumentException("denied"));
        var dialog = new UpdateGroupDialog(service, group, new I18nConfiguration(locale).messageSource(), locale, refresh);
        field(dialog, "Description").setValue("draft");
        button(dialog, "Save").click();
        assertEquals("denied", error(dialog));
        assertEquals("original", group.getDescription());
        assertEquals("draft", field(dialog, "Description").getValue());
        verifyNoInteractions(refresh);
    }

    @Test
    void freeIpaWritesOnlyChangedSingleValuedFields() {
        when(client.freeIpaUserDetails("test")).thenReturn(Map.of("mail", List.of("a", "b"), "sn", List.of("Doe")));
        var dialog = edit("freeipa", false);
        assertTrue(field(dialog, "update_user_dialog.email").isReadOnly());
        field(dialog, "update_user_dialog.last_name").setValue("Smith");
        button(dialog, "common.save").click();
        verify(client).updateUser("attributes", "test", Map.of("sn", "Smith"));
        verify(refresh).run();
    }

    @Test
    void freeIpaGroupPreservesUnchangedPosixSettings() {
        when(client.freeIpaGroupDetails("test")).thenReturn(Map.of("description", List.of("old"), "gidnumber", List.of("15")));
        var dialog = edit("freeipa", true);
        assertEquals("15", field(dialog, "freeipa.group_detail.gidnumber").getValue());
        field(dialog, "update_group_dialog.description").setValue("new");
        button(dialog, "common.save").click();
        verify(client).updateGroup("test", new FreeIpaGroupSettings("new", null, null));
        verify(refresh).run();
    }

    @Test
    void openLdapCnLoginAndPosixHomeAreValidated() {
        when(client.openLdapUserDetails("test")).thenReturn(new OpenLdapUserDto.Details("test",
                new OpenLdapUserDto.Profile("cn", "posixAccount"), new OpenLdapUserDto.Attributes("test", null, "/home/test")));
        var dialog = edit("openldap", false);
        assertTrue(field(dialog, "openldap.common_name").isReadOnly());
        var home = field(dialog, "openldap.home_directory");
        home.setValue("relative");
        button(dialog, "common.save").click();
        assertEquals("openldap.write_invalid", error(dialog));
        verifyNoInteractions(refresh);
        home.setValue("/srv/test");
        button(dialog, "common.save").click();
        verify(client).updateOpenLdapUserAttributes("test", new OpenLdapUserDto.Attributes(null, null, "/srv/test"));
        verify(refresh).run();
    }

    @Test
    void groupConflictPreservesDraftAndCancelNeverWrites() {
        when(client.openLdapCard("test", true)).thenReturn(Map.of("description", List.of("initial")))
                .thenReturn(Map.of("description", List.of("concurrent")));
        var dialog = edit("openldap", true);
        var description = field(dialog, "update_group_dialog.description");
        assertEquals("initial", description.getValue());
        description.setValue("draft");
        button(dialog, "common.save").click();
        assertEquals("catalog.changed", error(dialog));
        assertEquals("draft", description.getValue());
        button(dialog, "common.cancel").click();
        verify(client, never()).updateOpenLdapGroupDescription(any(), any());
        verifyNoInteractions(refresh);
    }

    @Test
    void openLdapGroupWritesDescriptionOnly() {
        when(client.openLdapCard("test", true)).thenReturn(Map.of("description", List.of("initial")));
        var dialog = edit("openldap", true);
        field(dialog, "update_group_dialog.description").setValue("new");
        button(dialog, "common.save").click();
        verify(client).updateOpenLdapGroupDescription("test", new OpenLdapDescriptionDto("new"));
        verify(refresh).run();
    }
}
